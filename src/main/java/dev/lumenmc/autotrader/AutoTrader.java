package dev.lumenmc.autotrader;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import dev.lumenmc.autotrader.net.ActionPayload;
import dev.lumenmc.autotrader.net.PanelPayload;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Vanilla lectern as an automatic trader: link an input chest, an output chest and a villager, then right click the lectern to
 * switch it on or off. Server-side only; no client mod needed.
 */
public final class AutoTrader implements ModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("lumenautotrader");
    /** The command as players type it (used in messages). */
    private static final String CMD = "lumen autotrader";
    private static final String AREA = "autotrader";
    private static final int PAGE = 8;
    private static final double REACH = 6.0;

    private static Path configFile;
    private static volatile Config config = new Config();
    private static TraderStore store = new TraderStore();
    private static Path dataFile;

    /** Players in the middle of linking. */
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    private enum Step { LECTERN, INPUT, OUTPUT, VILLAGER, ADD }

    private static final class Session {
        Step step = Step.LECTERN;
        final Trader draft = new Trader();
        /** ADD step: the existing trader that gets one more chest, and which kind: "input", "output" or "shulkers". */
        Trader target;
        String addKind;
        long expires;
    }

    public static Config config() { return config; }
    public static void setConfig(Config c) { config = c; }
    public static TraderStore store() { return store; }

    @Override
    public void onInitialize() {
        configFile = FabricLoader.getInstance().getConfigDir().resolve("lumenautotrader.json");
        config = Config.load(configFile, config);
        LOGGER.info("Auto-traders work every {} s, up to {} trades per cycle (enabled={})",
                config.intervalSeconds, config.tradesPerCycle, config.enabled);

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            dataFile = server.getWorldPath(LevelResource.ROOT).resolve("lumenautotrader.json");
            store = load(dataFile);
            SESSIONS.clear();
            LOGGER.info("{} auto-traders loaded", store.size());
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> save());
        ServerTickEvents.END_SERVER_TICK.register(AutoTrader::tick);
        PayloadTypeRegistry.clientboundPlay().register(PanelPayload.TYPE, PanelPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ActionPayload.TYPE, ActionPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(ActionPayload.TYPE, (payload, ctx) -> ctx.server().execute(() -> {
            try {
                Panel.handle(ctx.player(), payload);
            } catch (RuntimeException e) {
                LOGGER.error("Panel action failed", e);
            }
        }));
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (level.isClientSide() || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
            return onUseBlock(sp, (ServerLevel) level, hand, hit.getBlockPos());
        });
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
            return onUseEntity(sp, hand, entity);
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, ctx, selection) -> {
            dispatcher.register(net.minecraft.commands.Commands.literal("lumen").then(root(AREA)));
        });
    }

    // ---- ticking -------------------------------------------------------------------------------------------------

    private static void tick(MinecraftServer server) {
        long now = server.getTickCount();
        if (now % 20 == 0 && !SESSIONS.isEmpty()) expireSessions(server);
        Config c = config;
        int n = store.size();
        if (!c.enabled || n == 0) return;
        List<Trader> dead = null;
        for (int i = 0; i < n; i++) {
            Trader t = store.get(i);
            if (!t.on) continue;
            if (t.nextRun == 0) t.nextRun = now + (i % Math.max(1, c.intervalTicks(t.intervalSeconds)));
            if (now < t.nextRun) continue;
            t.nextRun = now + c.intervalTicks(t.intervalSeconds);
            ServerLevel level = level(server, t.dim);
            if (level == null) { t.status = Trader.Status.UNLOADED; continue; }
            BlockPos lectern = new BlockPos(t.x, t.y, t.z);
            if (!level.hasChunkAt(lectern)) { t.status = Trader.Status.UNLOADED; continue; }
            if (!Trading.isLectern(level, lectern)) {
                if (dead == null) dead = new ArrayList<>();
                dead.add(t);
                continue;
            }
            t.status = Trading.work(level, t, c);
        }
        if (dead != null) {
            for (Trader t : dead) store.remove(t);
            save();
            LOGGER.info("Removed {} auto-trader(s) whose lectern is gone", dead.size());
        }
    }

    private static void expireSessions(MinecraftServer server) {
        long now = System.currentTimeMillis();
        SESSIONS.entrySet().removeIf(e -> {
            if (e.getValue().expires > now) return false;
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p != null) p.sendSystemMessage(Lang.msg(p, "lumenautotrader.link.expired"));
            return true;
        });
    }

    private static ServerLevel level(MinecraftServer server, String dim) {
        Identifier id = Identifier.tryParse(dim);
        return id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    private static String dimOf(ServerLevel level) {
        return level.dimension().identifier().toString();
    }

    // ---- persistence ---------------------------------------------------------------------------------------------

    private static TraderStore load(Path file) {
        try {
            if (Files.exists(file)) return TraderStore.fromJson(Files.readString(file));
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Could not read {}; starting empty (the file is left untouched until the next change)", file, e);
        }
        return new TraderStore();
    }

    public static void save() {
        if (dataFile == null) return;
        try {
            Path tmp = dataFile.resolveSibling(dataFile.getFileName() + ".tmp");
            Files.writeString(tmp, store.toJson());
            Files.move(tmp, dataFile, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Could not save {}", dataFile, e);
        }
    }

    // ---- interaction ---------------------------------------------------------------------------------------------

    private static boolean isOp(ServerPlayer p) {
        return Commands.LEVEL_GAMEMASTERS.check(p.createCommandSourceStack().permissions());
    }

    static boolean canManage(ServerPlayer p, Trader t) {
        return isOp(p) || p.getUUID().toString().equals(t.owner);
    }

    private static void say(ServerPlayer p, boolean actionBar, String key, Object... args) {
        p.sendSystemMessage(Lang.msg(p, key, args), actionBar);
    }

    private static InteractionResult onUseBlock(ServerPlayer p, ServerLevel level, InteractionHand hand, BlockPos pos) {
        Session s = SESSIONS.get(p.getUUID());
        if (s != null) {
            if (hand == InteractionHand.MAIN_HAND) link(p, level, s, pos);
            return InteractionResult.SUCCESS_SERVER;
        }
        if (!Trading.isLectern(level, pos)) return InteractionResult.PASS;
        Trader t = store.find(dimOf(level), pos.getX(), pos.getY(), pos.getZ());
        if (t == null) return InteractionResult.PASS;
        boolean holdsToggle = isToggleItem(p.getItemInHand(hand));
        // Sneaking with anything else in hand keeps vanilla behaviour, so blocks can still be placed against the lectern.
        if (p.isSecondaryUseActive() && !holdsToggle && !p.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.SUCCESS_SERVER;
        if (!(p.isSecondaryUseActive() && holdsToggle)) {
            // Plain click: the LumenUI panel if the player's client has it, else what it is doing.
            if (Panel.available(p)) {
                Panel.open(p, level, t);
                return InteractionResult.SUCCESS_SERVER;
            }
            say(p, true, "lumenautotrader.info.short", Lang.tr(p.clientInformation().language(), t.on ? "lumenautotrader.word.on" : "lumenautotrader.word.off"),
                    statusText(p, t), Lang.tr(p.clientInformation().language(), "lumenautotrader.hint", itemName(config.toggleItem)));
            return InteractionResult.SUCCESS_SERVER;
        }
        if (!canManage(p, t)) {
            say(p, true, "lumenautotrader.toggle.not_yours", t.ownerName == null ? "?" : t.ownerName);
            return InteractionResult.SUCCESS_SERVER;
        }
        setOn(p, level, t, !t.on);
        return InteractionResult.SUCCESS_SERVER;
    }

    private static boolean isToggleItem(net.minecraft.world.item.ItemStack stack) {
        return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(config.toggleItem);
    }

    /** Switches a trader on or off and tells the player. Used by the lectern click and the LumenUI panel. */
    public static void setOn(ServerPlayer p, ServerLevel level, Trader t, boolean on) {
        t.on = on;
        if (t.on) {
            t.nextRun = level.getServer().getTickCount() + config.intervalTicks(t.intervalSeconds);
            t.status = Trading.work(level, t, config);
            say(p, true, "lumenautotrader.toggle.on", statusText(p, t));
        } else {
            t.status = Trader.Status.OFF;
            say(p, true, "lumenautotrader.toggle.off");
        }
        save();
    }

    private static InteractionResult onUseEntity(ServerPlayer p, InteractionHand hand, net.minecraft.world.entity.Entity entity) {
        Session s = SESSIONS.get(p.getUUID());
        if (s == null) return InteractionResult.PASS;
        if (hand == InteractionHand.MAIN_HAND) {
            if (s.step != Step.VILLAGER) say(p, false, "lumenautotrader.link.expect." + s.step.name().toLowerCase());
            else if (!(entity instanceof Villager v)) say(p, false, "lumenautotrader.link.not_villager");
            else if (!within(s.draft, v.getX(), v.getY(), v.getZ())) say(p, false, "lumenautotrader.link.far", config.range);
            else {
                s.draft.villager = v.getUUID().toString();
                finish(p, s);
            }
        }
        return InteractionResult.SUCCESS_SERVER;
    }

    private static boolean within(Trader t, double x, double y, double z) {
        double r = config.range + 0.5;
        double dx = x - (t.x + 0.5), dy = y - (t.y + 0.5), dz = z - (t.z + 0.5);
        return dx * dx + dy * dy + dz * dz <= r * r;
    }

    private static void link(ServerPlayer p, ServerLevel level, Session s, BlockPos pos) {
        s.expires = System.currentTimeMillis() + config.linkTimeoutSeconds * 1000L;
        switch (s.step) {
            case LECTERN -> {
                if (!Trading.isLectern(level, pos)) { say(p, false, "lumenautotrader.link.not_lectern"); return; }
                Trader old = store.find(dimOf(level), pos.getX(), pos.getY(), pos.getZ());
                if (old != null && !canManage(p, old)) { say(p, false, "lumenautotrader.toggle.not_yours", old.ownerName); return; }
                if (old == null) {
                    if (store.size() >= config.maxTotal) { say(p, false, "lumenautotrader.link.limit_total", config.maxTotal); return; }
                    if (!isOp(p) && store.countOwned(p.getUUID().toString()) >= config.maxPerPlayer) {
                        say(p, false, "lumenautotrader.link.limit_player", config.maxPerPlayer);
                        return;
                    }
                }
                s.draft.dim = dimOf(level);
                s.draft.x = pos.getX(); s.draft.y = pos.getY(); s.draft.z = pos.getZ();
                s.step = Step.INPUT;
                say(p, false, "lumenautotrader.link.lectern_ok");
            }
            case INPUT -> {
                if (!checkChest(p, level, s, pos)) return;
                s.draft.inX = pos.getX(); s.draft.inY = pos.getY(); s.draft.inZ = pos.getZ();
                s.step = Step.OUTPUT;
                say(p, false, "lumenautotrader.link.input_ok");
            }
            case OUTPUT -> {
                if (!checkChest(p, level, s, pos)) return;
                BlockPos in = new BlockPos(s.draft.inX, s.draft.inY, s.draft.inZ);
                if (Trading.sameContainer(level, in, pos)) { say(p, false, "lumenautotrader.link.same_container"); return; }
                s.draft.outX = pos.getX(); s.draft.outY = pos.getY(); s.draft.outZ = pos.getZ();
                s.step = Step.VILLAGER;
                say(p, false, "lumenautotrader.link.output_ok");
            }
            case VILLAGER -> say(p, false, "lumenautotrader.link.expect.villager");
            case ADD -> addChest(p, level, s, pos);
        }
    }

    /** Adds the clicked chest to an existing trader as one more input, output or shulker chest. */
    private static void addChest(ServerPlayer p, ServerLevel level, Session s, BlockPos pos) {
        Trader t = s.target;
        if (store.find(t.dim, t.x, t.y, t.z) != t) { SESSIONS.remove(p.getUUID()); say(p, false, "lumenautotrader.link.expired"); return; }
        if (!checkChest(p, level, s.target, pos)) return;
        for (int[] used : allChests(t)) {
            if (Trading.sameContainer(level, new BlockPos(used[0], used[1], used[2]), pos)) { say(p, false, "lumenautotrader.link.same_container"); return; }
        }
        int[] at = {pos.getX(), pos.getY(), pos.getZ()};
        switch (s.addKind) {
            case "input" -> {
                if (t.moreIn.size() >= config.maxExtraChests) { say(p, false, "lumenautotrader.add.limit", config.maxExtraChests); return; }
                t.moreIn.add(at);
            }
            case "output" -> {
                if (t.moreOut.size() >= config.maxExtraChests) { say(p, false, "lumenautotrader.add.limit", config.maxExtraChests); return; }
                t.moreOut.add(at);
            }
            default -> { t.hasShulkers = true; t.shX = at[0]; t.shY = at[1]; t.shZ = at[2]; }
        }
        SESSIONS.remove(p.getUUID());
        save();
        say(p, false, "lumenautotrader.add.done." + s.addKind);
    }

    /** All chests a trader uses (input, output and the shulker chest). */
    static List<int[]> allChests(Trader t) {
        List<int[]> all = new ArrayList<>(t.inputs());
        all.addAll(t.outputs());
        if (t.hasShulkers) all.add(new int[]{t.shX, t.shY, t.shZ});
        return all;
    }

    private static boolean checkChest(ServerPlayer p, ServerLevel level, Session s, BlockPos pos) {
        return checkChest(p, level, s.draft, pos);
    }

    private static boolean checkChest(ServerPlayer p, ServerLevel level, Trader t, BlockPos pos) {
        if (Trading.containerAt(level, pos) == null) { say(p, false, "lumenautotrader.link.not_container"); return false; }
        if (!within(t, pos.getX(), pos.getY(), pos.getZ())) { say(p, false, "lumenautotrader.link.far", config.range); return false; }
        return true;
    }

    private static void finish(ServerPlayer p, Session s) {
        Trader t = s.draft;
        Trader old = store.find(t.dim, t.x, t.y, t.z);
        t.owner = old != null && old.owner != null ? old.owner : p.getUUID().toString();
        t.ownerName = old != null && old.ownerName != null ? old.ownerName : p.getGameProfile().name();
        t.filter = old == null ? null : old.filter;
        if (old != null) {
            t.intervalSeconds = old.intervalSeconds; t.tradesPerCycle = old.tradesPerCycle;
            t.compress = old.compress; t.hasShulkers = old.hasShulkers; t.shX = old.shX; t.shY = old.shY; t.shZ = old.shZ;
        }
        t.on = false;
        t.status = Trader.Status.OFF;
        store.put(t);
        SESSIONS.remove(p.getUUID());
        save();
        say(p, false, "lumenautotrader.link.done");
    }

    // ---- commands ------------------------------------------------------------------------------------------------

    private static LiteralArgumentBuilder<CommandSourceStack> root(String name) {
        return Commands.literal(name)
                .then(Commands.literal("link").executes(ctx -> startLink(ctx.getSource())))
                .then(Commands.literal("cancel").executes(ctx -> cancel(ctx.getSource())))
                .then(Commands.literal("add")
                        .then(Commands.literal("input").executes(ctx -> startAdd(ctx.getSource(), "input")))
                        .then(Commands.literal("output").executes(ctx -> startAdd(ctx.getSource(), "output")))
                        .then(Commands.literal("shulkers").executes(ctx -> startAdd(ctx.getSource(), "shulkers"))))
                .then(Commands.literal("clear")
                        .then(Commands.literal("extras").executes(ctx -> clearExtras(ctx.getSource())))
                        .then(Commands.literal("shulkers").executes(ctx -> clearShulkers(ctx.getSource()))))
                .then(Commands.literal("list")
                        .executes(ctx -> list(ctx.getSource(), 1))
                        .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                .executes(ctx -> list(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "page")))))
                .then(Commands.literal("info").executes(ctx -> info(ctx.getSource())))
                .then(Commands.literal("panel").executes(ctx -> panel(ctx.getSource())))
                .then(Commands.literal("remove")
                        .then(Commands.argument("index", IntegerArgumentType.integer(1))
                                .executes(ctx -> removeIndex(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "index"))))
                        .then(Commands.literal("look").executes(ctx -> removeLooking(ctx.getSource())))
                        .then(Commands.literal("at")
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .executes(ctx -> removeAt(ctx.getSource(), BlockPosArgument.getBlockPos(ctx, "pos"))))))
                .then(Commands.literal("trade")
                        .executes(ctx -> tradeList(ctx.getSource(), null))
                        .then(Commands.literal("at").then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(ctx -> tradeList(ctx.getSource(), BlockPosArgument.getBlockPos(ctx, "pos")))))
                        .then(Commands.literal("any").executes(ctx -> tradeSet(ctx.getSource(), 0, null))
                                .then(Commands.literal("at").then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .executes(ctx -> tradeSet(ctx.getSource(), 0, BlockPosArgument.getBlockPos(ctx, "pos"))))))
                        .then(Commands.argument("number", IntegerArgumentType.integer(1))
                                .executes(ctx -> tradeSet(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "number"), null))
                                .then(Commands.literal("at").then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .executes(ctx -> tradeSet(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "number"),
                                                BlockPosArgument.getBlockPos(ctx, "pos")))))))
                .then(Commands.literal("set")
                        .then(Commands.literal("compress")
                                .then(Commands.argument("value", com.mojang.brigadier.arguments.BoolArgumentType.bool())
                                        .executes(ctx -> setCompress(ctx.getSource(), com.mojang.brigadier.arguments.BoolArgumentType.getBool(ctx, "value")))))
                        .then(Commands.literal("interval")
                                .then(Commands.literal("default").executes(ctx -> setInterval(ctx.getSource(), 0)))
                                .then(Commands.argument("seconds", DoubleArgumentType.doubleArg(0.05, 3600))
                                        .executes(ctx -> setInterval(ctx.getSource(), DoubleArgumentType.getDouble(ctx, "seconds")))))
                        .then(Commands.literal("trades")
                                .then(Commands.literal("default").executes(ctx -> setTrades(ctx.getSource(), 0)))
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 1000))
                                        .executes(ctx -> setTrades(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "count"))))))
                .then(Commands.literal("filter")
                        .then(Commands.literal("any").executes(ctx -> filter(ctx.getSource(), null)))
                        .then(Commands.argument("item", IdentifierArgument.id())
                                .suggests((c, b) -> SharedSuggestionProvider.suggestResource(BuiltInRegistries.ITEM.keySet().stream(), b))
                                .executes(ctx -> filter(ctx.getSource(), IdentifierArgument.getId(ctx, "item")))))
                .then(Commands.literal("reload").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .executes(ctx -> reload(ctx.getSource())));
    }

    private static List<Trader> visible(CommandSourceStack src) {
        ServerPlayer p = src.getPlayer();
        List<Trader> out = new ArrayList<>();
        for (Trader t : store.all()) if (p == null || canManage(p, t)) out.add(t);
        return out;
    }

    private static String lang(CommandSourceStack src) {
        ServerPlayer p = src.getPlayer();
        return p == null ? null : p.clientInformation().language();
    }

    private static String statusText(ServerPlayer p, Trader t) {
        return Lang.tr(p == null ? null : p.clientInformation().language(), "lumenautotrader.status." + t.status.name().toLowerCase());
    }

    private static String shortDim(String dim) {
        return dim.startsWith("minecraft:") ? dim.substring(10) : dim;
    }

    private static String itemName(String id) {
        return id == null ? null : id.startsWith("minecraft:") ? id.substring(10) : id;
    }

    private static int startLink(CommandSourceStack src) {
        ServerPlayer p = src.getPlayer();
        if (p == null) { src.sendFailure(Component.literal("Players only.")); return 0; }
        Session s = new Session();
        s.expires = System.currentTimeMillis() + config.linkTimeoutSeconds * 1000L;
        SESSIONS.put(p.getUUID(), s);
        src.sendSuccess(() -> Lang.msg(src, "lumenautotrader.link.start", config.linkTimeoutSeconds, CMD), false);
        return Command.SINGLE_SUCCESS;
    }

    /** Next right click on a chest adds it to the trader the player is looking at. */
    private static int startAdd(CommandSourceStack src, String kind) {
        Trader t = mine(src, null);
        if (t == null) return 0;
        startAdd(src.getPlayer(), t, kind);
        return Command.SINGLE_SUCCESS;
    }

    /** Starts the "click the chest to add" step for a trader the player manages (also used by the LumenUI panel). */
    public static void startAdd(ServerPlayer p, Trader t, String kind) {
        Session s = new Session();
        s.step = Step.ADD;
        s.target = t;
        s.addKind = kind;
        s.expires = System.currentTimeMillis() + config.linkTimeoutSeconds * 1000L;
        SESSIONS.put(p.getUUID(), s);
        say(p, false, "lumenautotrader.add.start." + kind, config.linkTimeoutSeconds);
    }

    public static int clearExtrasOf(Trader t) {
        int n = (t.moreIn == null ? 0 : t.moreIn.size()) + (t.moreOut == null ? 0 : t.moreOut.size());
        t.moreIn = new ArrayList<>();
        t.moreOut = new ArrayList<>();
        save();
        return n;
    }

    private static int clearExtras(CommandSourceStack src) {
        Trader t = mine(src, null);
        if (t == null) return 0;
        int n = clearExtrasOf(t);
        src.sendSuccess(() -> Lang.msg(src, "lumenautotrader.add.cleared", n), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int clearShulkers(CommandSourceStack src) {
        Trader t = mine(src, null);
        if (t == null) return 0;
        t.hasShulkers = false;
        save();
        src.sendSuccess(() -> Lang.msg(src, "lumenautotrader.add.shulkers_cleared"), false);
        return Command.SINGLE_SUCCESS;
    }

    public static void setCompressFor(Trader t, boolean on) {
        t.compress = on;
        save();
    }

    private static int setCompress(CommandSourceStack src, boolean on) {
        Trader t = mine(src, null);
        if (t == null) return 0;
        setCompressFor(t, on);
        src.sendSuccess(() -> Lang.msg(src, on ? "lumenautotrader.compress.on" : "lumenautotrader.compress.off"), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int cancel(CommandSourceStack src) {
        ServerPlayer p = src.getPlayer();
        if (p == null || SESSIONS.remove(p.getUUID()) == null) {
            src.sendFailure(Lang.msg(src, "lumenautotrader.link.none"));
            return 0;
        }
        src.sendSuccess(() -> Lang.msg(src, "lumenautotrader.link.cancelled"), false);
        return Command.SINGLE_SUCCESS;
    }

    private static Trader lookedTrader(CommandSourceStack src) {
        ServerPlayer player = src.getPlayer();
        if (player == null) return null;
        HitResult hit = player.pick(REACH, 1.0F, false);
        if (!(hit instanceof BlockHitResult b) || hit.getType() != HitResult.Type.BLOCK) return null;
        BlockPos pos = b.getBlockPos();
        return store.find(dimOf(src.getLevel()), pos.getX(), pos.getY(), pos.getZ());
    }

    /** The trader the player is looking at, or null after telling them why not (or not yours). */
    private static Trader mine(CommandSourceStack src, BlockPos at) {
        Trader t;
        if (at != null) t = store.find(dimOf(src.getLevel()), at.getX(), at.getY(), at.getZ());
        else t = lookedTrader(src);
        if (t == null) { src.sendFailure(Lang.msg(src, "lumenautotrader.look.none")); return null; }
        ServerPlayer p = src.getPlayer();
        if (p != null && !canManage(p, t)) { src.sendFailure(Lang.msg(src, "lumenautotrader.toggle.not_yours", t.ownerName)); return null; }
        return t;
    }

    private static String offerLine(String l, int number, net.minecraft.world.item.trading.MerchantOffer o) {
        var a = o.getCostA();
        var b = o.getCostB();
        String cost = a.getCount() + " " + a.getHoverName().getString() + (b.isEmpty() ? "" : " + " + b.getCount() + " " + b.getHoverName().getString());
        var r = o.getResult();
        return Lang.tr(l, "lumenautotrader.trade.line", number, cost, r.getCount() + " " + r.getHoverName().getString(), o.getUses(), o.getMaxUses());
    }

    private static int tradeList(CommandSourceStack src, BlockPos at) {
        Trader t = mine(src, at);
        if (t == null) return 0;
        var v = Trading.villager(src.getLevel(), t);
        if (v == null) { src.sendFailure(Lang.msg(src, "lumenautotrader.status.villager_missing")); return 0; }
        String l = lang(src);
        var offers = v.getOffers();
        if (offers.isEmpty()) { src.sendFailure(Lang.msg(src, "lumenautotrader.trade.none")); return 0; }
        int current = t.tradeIndex == null ? -2 : Trading.chosenOffer(offers, t);
        src.sendSuccess(() -> Lang.msg(src, "lumenautotrader.trade.header"), false);
        for (int i = 0; i < offers.size(); i++) {
            String line = (i == current ? "> " : "  ") + offerLine(l, i + 1, offers.get(i));
            String cmd = "/execute in " + t.dim + " run " + CMD + " trade " + (i + 1) + " at " + t.x + " " + t.y + " " + t.z;
            MutableComponent pick = Component.literal(" [" + Lang.tr(l, "lumenautotrader.trade.pick") + "]").withStyle(Style.EMPTY
                    .withColor(0x55FF55).withClickEvent(new ClickEvent.RunCommand(cmd)));
            src.sendSuccess(() -> Component.literal(line).append(pick), false);
        }
        return offers.size();
    }

    /** number 1.. picks that offer of the villager; 0 = any offer. */
    private static int tradeSet(CommandSourceStack src, int number, BlockPos at) {
        Trader t = mine(src, at);
        if (t == null) return 0;
        if (number == 0) {
            t.tradeIndex = null; t.tradeResult = null; t.tradeCost = null;
            save();
            src.sendSuccess(() -> Lang.msg(src, "lumenautotrader.trade.cleared"), false);
            return Command.SINGLE_SUCCESS;
        }
        int r = applyTrade(src.getLevel(), t, number);
        if (r == -1) { src.sendFailure(Lang.msg(src, "lumenautotrader.status.villager_missing")); return 0; }
        if (r == -2) { src.sendFailure(Lang.msg(src, "lumenautotrader.trade.bad", number, Trading.villager(src.getLevel(), t).getOffers().size())); return 0; }
        var o = Trading.villager(src.getLevel(), t).getOffers().get(number - 1);
        src.sendSuccess(() -> Lang.msg(src, "lumenautotrader.trade.set", offerLine(lang(src), number, o)), false);
        return Command.SINGLE_SUCCESS;
    }

    /** Picks offer number (1..) of the villager, or 0 for any. Returns 0 ok, -1 villager not found, -2 no such offer. */
    public static int applyTrade(ServerLevel level, Trader t, int number) {
        if (number <= 0) {
            t.tradeIndex = null; t.tradeResult = null; t.tradeCost = null;
            save();
            return 0;
        }
        var v = Trading.villager(level, t);
        if (v == null) return -1;
        var offers = v.getOffers();
        if (number > offers.size()) return -2;
        var o = offers.get(number - 1);
        t.tradeIndex = number - 1;
        t.tradeResult = Trading.resultId(o);
        t.tradeCost = Trading.costId(o);
        save();
        return 0;
    }

    private static int setInterval(CommandSourceStack src, double seconds) {
        Trader t = mine(src, null);
        if (t == null) return 0;
        t.intervalSeconds = seconds;
        save();
        double eff = config.intervalTicks(seconds) / 20.0;
        src.sendSuccess(() -> Lang.msg(src, "lumenautotrader.set.interval", eff), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int setTrades(CommandSourceStack src, int count) {
        Trader t = mine(src, null);
        if (t == null) return 0;
        t.tradesPerCycle = count;
        save();
        int eff = config.tradesPerCycle(count);
        src.sendSuccess(() -> Lang.msg(src, "lumenautotrader.set.trades", eff), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int panel(CommandSourceStack src) {
        Trader t = lookedTrader(src);
        ServerPlayer p = src.getPlayer();
        if (t == null || p == null) { src.sendFailure(Lang.msg(src, "lumenautotrader.look.none")); return 0; }
        if (!Panel.available(p)) { src.sendFailure(Lang.msg(src, "lumenautotrader.panel.missing")); return 0; }
        Panel.open(p, src.getLevel(), t);
        return Command.SINGLE_SUCCESS;
    }

    private static int info(CommandSourceStack src) {
        Trader t = lookedTrader(src);
        if (t == null) { src.sendFailure(Lang.msg(src, "lumenautotrader.look.none")); return 0; }
        String l = lang(src);
        String filter = t.filter == null ? Lang.tr(l, "lumenautotrader.filter.any_word") : itemName(t.filter);
        String on = Lang.tr(l, t.on ? "lumenautotrader.word.on" : "lumenautotrader.word.off");
        String st = Lang.tr(l, "lumenautotrader.status." + t.status.name().toLowerCase());
        double sec = config.intervalTicks(t.intervalSeconds) / 20.0;
        String trade = t.tradeIndex == null ? Lang.tr(l, "lumenautotrader.filter.any_word") : "#" + (t.tradeIndex + 1) + " " + itemName(t.tradeResult);
        src.sendSuccess(() -> Component.literal(Lang.tr(l, "lumenautotrader.info", on, st, filter, t.traded,
                t.ownerName == null ? "?" : t.ownerName, sec, config.tradesPerCycle(t.tradesPerCycle), trade)), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int filter(CommandSourceStack src, Identifier item) {
        Trader t = lookedTrader(src);
        if (t == null) { src.sendFailure(Lang.msg(src, "lumenautotrader.look.none")); return 0; }
        ServerPlayer p = src.getPlayer();
        if (p != null && !canManage(p, t)) { src.sendFailure(Lang.msg(src, "lumenautotrader.toggle.not_yours", t.ownerName)); return 0; }
        if (item != null && !BuiltInRegistries.ITEM.containsKey(item)) {
            src.sendFailure(Lang.msg(src, "lumenautotrader.filter.unknown", item.toString()));
            return 0;
        }
        t.filter = item == null ? null : item.toString();
        save();
        src.sendSuccess(() -> item == null ? Lang.msg(src, "lumenautotrader.filter.cleared")
                : Lang.msg(src, "lumenautotrader.filter.set", itemName(item.toString())), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int removeIndex(CommandSourceStack src, int index) {
        List<Trader> v = visible(src);
        if (index < 1 || index > v.size()) { src.sendFailure(Lang.msg(src, "lumenautotrader.remove.none", index)); return 0; }
        return removed(src, v.get(index - 1));
    }

    private static int removeLooking(CommandSourceStack src) {
        Trader t = lookedTrader(src);
        if (t == null) { src.sendFailure(Lang.msg(src, "lumenautotrader.look.none")); return 0; }
        return removed(src, t);
    }

    private static int removeAt(CommandSourceStack src, BlockPos pos) {
        Trader t = store.find(dimOf(src.getLevel()), pos.getX(), pos.getY(), pos.getZ());
        if (t == null) { src.sendFailure(Lang.msg(src, "lumenautotrader.remove.none_at", pos.getX(), pos.getY(), pos.getZ())); return 0; }
        return removed(src, t);
    }

    private static int removed(CommandSourceStack src, Trader t) {
        ServerPlayer p = src.getPlayer();
        if (p != null && !canManage(p, t)) { src.sendFailure(Lang.msg(src, "lumenautotrader.toggle.not_yours", t.ownerName)); return 0; }
        store.remove(t);
        save();
        src.sendSuccess(() -> Lang.msg(src, "lumenautotrader.remove.ok", t.x, t.y, t.z), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int reload(CommandSourceStack src) {
        Config previous = config;
        config = Config.load(configFile, previous);
        if (config == previous) { src.sendFailure(Lang.msg(src, "lumenautotrader.reload.failed")); return 0; }
        src.sendSuccess(() -> Lang.msg(src, "lumenautotrader.reload.ok", config.intervalSeconds, config.tradesPerCycle, config.range), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int list(CommandSourceStack src, int page) {
        List<Trader> v = visible(src);
        int n = v.size();
        if (n == 0) { src.sendSuccess(() -> Lang.msg(src, "lumenautotrader.list.empty", CMD), false); return Command.SINGLE_SUCCESS; }
        int pages = (n + PAGE - 1) / PAGE;
        int pg = Math.min(page, pages);
        src.sendSuccess(() -> Lang.msg(src, "lumenautotrader.list.header", n, pg, pages), false);
        String l = lang(src);
        for (int i = (pg - 1) * PAGE; i < Math.min(n, pg * PAGE); i++) {
            Trader t = v.get(i);
            String st = Lang.tr(l, t.on ? "lumenautotrader.status." + t.status.name().toLowerCase() : "lumenautotrader.status.off");
            String f = t.filter == null ? "*" : itemName(t.filter);
            String line = Lang.tr(l, "lumenautotrader.list.entry", i + 1, t.x, t.y, t.z, shortDim(t.dim), f, st);
            String cmd = "/execute in " + t.dim + " run " + CMD + " remove at " + t.x + " " + t.y + " " + t.z;
            MutableComponent remove = Component.literal(" [x]").withStyle(Style.EMPTY
                    .withColor(0xFF5555)
                    .withClickEvent(new ClickEvent.SuggestCommand(cmd))
                    .withHoverEvent(new HoverEvent.ShowText(Lang.msg(src, "lumenautotrader.list.remove.hover"))));
            src.sendSuccess(() -> Component.literal(line).append(remove), false);
        }
        return n;
    }
}
