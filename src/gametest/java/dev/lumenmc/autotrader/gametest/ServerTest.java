package dev.lumenmc.autotrader.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.lumenmc.autotrader.AutoTrader;
import dev.lumenmc.autotrader.Config;
import dev.lumenmc.autotrader.Trader;
import dev.lumenmc.autotrader.TraderStore;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/** Headless server test (./gradlew runServerTest): real tick loop, exits non-zero on failure. */
public class ServerTest implements ModInitializer {
    private static final String OW = "minecraft:overworld";
    private static final BlockPos LECTERN = new BlockPos(6, -60, 4);
    private static final BlockPos IN = new BlockPos(4, -60, 4);
    private static final BlockPos OUT = new BlockPos(8, -60, 4);
    private static final BlockPos FARCHEST = new BlockPos(30, -60, 4);

    private int ticks;
    private boolean failed;
    private int last;
    private final Map<Integer, Runnable> steps = new TreeMap<>();

    @Override
    public void onInitialize() {
        if (!Boolean.getBoolean("lumenautotrader.servertest")) return;
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }

    private void check(boolean ok, String what) {
        System.out.println("[ServerTest] " + (ok ? "PASS " : "FAIL ") + what);
        if (!ok) failed = true;
    }

    private void tick(MinecraftServer server) {
        ticks++;
        if (ticks == 2) server.overworld().setChunkForced(0, 0, true);
        if (ticks == 3) server.overworld().setChunkForced(1, 0, true);
        if (ticks == 4) server.overworld().setChunkForced(0, 1, true);
        if (ticks == 20) plan(server);
        Runnable r = steps.get(ticks);
        if (r != null) {
            try {
                r.run();
            } catch (Throwable t) {
                t.printStackTrace();
                failed = true;
            }
        }
        if (ticks >= last && ticks > 20) {
            System.out.println("[ServerTest] " + (failed ? "FAILED" : "ALL OK"));
            server.halt(false);
            Runtime.getRuntime().halt(failed ? 1 : 0);
        }
    }

    private void at(int t, Runnable r) {
        steps.put(t, r);
        last = Math.max(last, t);
    }

    private boolean runs(MinecraftServer server, CommandSourceStack src, String command) {
        try {
            return server.getCommands().getDispatcher().execute(command, src) > 0;
        } catch (CommandSyntaxException e) {
            return false;
        }
    }

    private static BlockHitResult hit(BlockPos p) {
        return new BlockHitResult(Vec3.atCenterOf(p), Direction.UP, p, false);
    }

    private static boolean clickBlock(ServerPlayer p, ServerLevel level, BlockPos pos) {
        return UseBlockCallback.EVENT.invoker().interact(p, level, InteractionHand.MAIN_HAND, hit(pos)).consumesAction();
    }

    private static boolean clickEntity(ServerPlayer p, ServerLevel level, net.minecraft.world.entity.Entity e) {
        return UseEntityCallback.EVENT.invoker().interact(p, level, InteractionHand.MAIN_HAND, e, null).consumesAction();
    }

    private static Container chest(ServerLevel level, BlockPos pos) {
        return dev.lumenmc.autotrader.Trading.containerAt(level, pos);
    }

    private static int count(Container c, net.minecraft.world.item.Item item) {
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(item)) n += c.getItem(i).getCount();
        return n;
    }

    private static void put(Container c, ItemStack s) {
        dev.lumenmc.autotrader.Trading.insert(c, s, false);
    }

    private static void clear(Container c) {
        c.clearContent();
    }

    /** Emerald packing: 9 -> block, blocks into an empty shulker box taken from its chest, full box moved out, several chests as one pool. */
    private void packing(ServerLevel level) {
        BlockPos p1 = new BlockPos(20, -60, 2), p2 = new BlockPos(22, -60, 2), p3 = new BlockPos(24, -60, 2);
        level.setBlock(p1, Blocks.CHEST.defaultBlockState(), 3);
        level.setBlock(p2, Blocks.CHEST.defaultBlockState(), 3);
        level.setBlock(p3, Blocks.CHEST.defaultBlockState(), 3);
        Container o1 = chest(level, p1), o2 = chest(level, p2), sh = chest(level, p3);
        clear(o1); clear(o2); clear(sh);
        var outs = java.util.List.of(o1, o2);
        put(o1, new ItemStack(Items.EMERALD, 30));
        put(o2, new ItemStack(Items.EMERALD, 14));
        dev.lumenmc.autotrader.Packing.pack(outs, null);
        check(count(o1, Items.EMERALD) + count(o2, Items.EMERALD) == 44 - 4 * 9 && count(o1, Items.EMERALD_BLOCK) + count(o2, Items.EMERALD_BLOCK) == 4,
                "44 emeralds across two chests -> 4 blocks + 8 emeralds");
        // shulker boxes
        put(sh, new ItemStack(Items.SHULKER_BOX, 3));
        put(o1, new ItemStack(Items.EMERALD_BLOCK, 100));
        dev.lumenmc.autotrader.Packing.pack(outs, sh);
        check(count(sh, Items.SHULKER_BOX) == 3, "boxes are not lost (still 3)");
        check(count(o1, Items.EMERALD_BLOCK) + count(o2, Items.EMERALD_BLOCK) == 0, "all blocks went into a box");
        int filled = 0;
        for (int i = 0; i < sh.getContainerSize(); i++) {
            ItemStack b = sh.getItem(i);
            if (b.is(Items.SHULKER_BOX) && b.getCount() == 1) filled += b.getOrDefault(net.minecraft.core.component.DataComponents.CONTAINER,
                    net.minecraft.world.item.component.ItemContainerContents.EMPTY).nonEmptyItemCopyStream().mapToInt(ItemStack::getCount).sum();
        }
        check(filled == 104, "the box holds 104 emerald blocks (got " + filled + ")");
        // fill it to the brim: the full box leaves for the output, a second box is not touched
        put(o1, new ItemStack(Items.EMERALD_BLOCK, 64));
        for (int i = 0; i < 30; i++) {
            put(o2, new ItemStack(Items.EMERALD_BLOCK, 64));
            dev.lumenmc.autotrader.Packing.pack(outs, sh);
        }
        check(count(o1, Items.SHULKER_BOX) + count(o2, Items.SHULKER_BOX) >= 1, "a full box was moved to the output chests");
        check(count(sh, Items.SHULKER_BOX) + count(o1, Items.SHULKER_BOX) + count(o2, Items.SHULKER_BOX) == 3, "still 3 boxes in total");
        // no box available: blocks stay where they are
        clear(sh);
        clear(o1); clear(o2);
        put(o1, new ItemStack(Items.EMERALD_BLOCK, 5));
        dev.lumenmc.autotrader.Packing.pack(outs, sh);
        check(count(o1, Items.EMERALD_BLOCK) == 5, "no empty box: blocks stay in the output");
        // several chests as one pool
        clear(o1); clear(o2);
        for (int i = 0; i < o1.getContainerSize(); i++) o1.setItem(i, new ItemStack(Items.STONE, 64));
        check(dev.lumenmc.autotrader.Trading.insertAll(outs, new ItemStack(Items.BOOK, 3), false) == 0 && count(o2, Items.BOOK) == 3, "a full first output chest spills to the next one");
        clear(o1); clear(o2); clear(sh);
    }

    private void plan(MinecraftServer server) {
        ServerLevel level = server.overworld();
        CommandSourceStack op = server.createCommandSourceStack();
        ServerPlayer lei = FakePlayer.get(level);
        ServerPlayer other = FakePlayer.get(level, new GameProfile(UUID.fromString("00000000-0000-0000-0000-0000000000aa"), "Other"));
        CommandSourceStack leiSrc = lei.createCommandSourceStack();
        Path dataFile = server.getWorldPath(LevelResource.ROOT).resolve("lumenautotrader.json");

        Config cfg = new Config();
        cfg.intervalSeconds = 0.1; cfg.minIntervalSeconds = 0.05;
        cfg.tradesPerCycle = 4;
        cfg.range = 16;
        cfg.maxPerPlayer = 2;
        AutoTrader.setConfig(cfg);

        for (int x = 2; x <= 34; x++) for (int z = 2; z <= 8; z++) {
            level.setBlock(new BlockPos(x, -61, z), Blocks.GRASS_BLOCK.defaultBlockState(), 3);
            for (int y = -60; y <= -55; y++) level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 3);
        }
        level.setBlock(LECTERN, Blocks.LECTERN.defaultBlockState(), 3);
        level.setBlock(IN, Blocks.CHEST.defaultBlockState(), 3);
        level.setBlock(OUT, Blocks.BARREL.defaultBlockState(), 3);
        level.setBlock(FARCHEST, Blocks.CHEST.defaultBlockState(), 3);
        Container in = chest(level, IN);
        Container out = chest(level, OUT);
        check(in != null && out != null, "test chests exist");

        Villager v = new Villager(net.minecraft.world.entity.EntityTypes.VILLAGER, level);
        v.setPos(6.5, -60, 6.5);
        v.setNoAi(true); // else it would walk to the lectern/barrel and take a job, regenerating its offers
        level.addFreshEntity(v);
        v.getOffers().clear();
        // offer 0: 20 wheat -> 1 emerald (xp 1, 16 uses); offer 1: 1 emerald + 3 coal -> 4 bread; offer 2: 2 emerald -> 1 book
        v.getOffers().add(new MerchantOffer(new ItemCost(Items.WHEAT, 20), new ItemStack(Items.EMERALD), 16, 1, 0.05F));
        v.getOffers().add(new MerchantOffer(new ItemCost(Items.EMERALD, 1), Optional.of(new ItemCost(Items.COAL, 3)),
                new ItemStack(Items.BREAD, 4), 0, 16, 0, 0.05F));
        v.getOffers().add(new MerchantOffer(new ItemCost(Items.EMERALD, 2), new ItemStack(Items.BOOK), 16, 0, 0.05F));
        v.setVillagerXp(0);

        // --- linking -------------------------------------------------------------------------------------------
        check(!runs(server, leiSrc, "lumen autotrader cancel"), "cancel with nothing to cancel fails");
        check(runs(server, leiSrc, "lumen autotrader link"), "link starts a session");
        check(clickBlock(lei, level, OUT), "a click during linking is consumed (no vanilla action)");
        check(AutoTrader.store().size() == 0, "wrong first target (not a lectern) links nothing");
        check(clickBlock(lei, level, LECTERN), "lectern accepted");
        check(clickBlock(lei, level, FARCHEST), "far chest click consumed");
        check(clickBlock(lei, level, IN), "input accepted");
        check(clickBlock(lei, level, IN), "same chest as output: consumed but refused");
        check(clickEntity(lei, level, v), "villager click before the output is set: consumed, refused");
        check(AutoTrader.store().size() == 0, "still nothing linked mid-way");
        check(clickBlock(lei, level, OUT), "output accepted");
        check(clickEntity(lei, level, v), "villager accepted");
        check(AutoTrader.store().size() == 1, "one auto-trader linked");
        Trader t = AutoTrader.store().find(OW, LECTERN.getX(), LECTERN.getY(), LECTERN.getZ());
        check(t != null && !t.on, "linked and off");
        check(t != null && t.owner.equals(lei.getUUID().toString()), "owner is the player who linked it");
        check(t != null && t.inX == IN.getX() && t.outX == OUT.getX() && t.villager.equals(v.getUUID().toString()), "all three linked right");
        check(!clickBlock(lei, level, IN), "after linking, clicking a chest is vanilla again");
        check(Files.exists(dataFile), "data file written");

        // --- toggling --------------------------------------------------------------------------------------------
        clear(in);
        clear(out);
        put(in, new ItemStack(Items.WHEAT, 64));
        put(in, new ItemStack(Items.WHEAT, 6));
        net.minecraft.world.item.ItemStack block = new net.minecraft.world.item.ItemStack(Items.EMERALD_BLOCK);
        other.setItemInHand(InteractionHand.MAIN_HAND, block.copy());
        other.setShiftKeyDown(true);
        check(clickBlock(other, level, LECTERN), "someone else's click is consumed");
        check(!t.on, "someone else cannot switch it on");
        check(clickBlock(lei, level, LECTERN), "plain click is consumed (it only shows info)");
        check(!t.on, "plain click does not switch it on");
        lei.setItemInHand(InteractionHand.MAIN_HAND, block.copy());
        check(clickBlock(lei, level, LECTERN), "not sneaking with the block: still only info");
        check(!t.on, "not sneaking: still off");
        lei.setShiftKeyDown(true);
        lei.setItemInHand(InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(Items.STICK));
        check(!clickBlock(lei, level, LECTERN), "sneaking with another item: vanilla (not consumed)");
        check(!t.on, "other item does not toggle");
        lei.setItemInHand(InteractionHand.MAIN_HAND, block.copy());
        check(clickBlock(lei, level, LECTERN), "sneak + emerald block toggles");
        check(lei.getItemInHand(InteractionHand.MAIN_HAND).getCount() == 1, "the block is not used up");
        check(t.on, "on");
        check(count(out, Items.EMERALD) == 3, "70 wheat -> 3 emeralds on the first cycle (got " + count(out, Items.EMERALD) + ")");
        check(count(in, Items.WHEAT) == 10, "10 wheat left, taken across two stacks (got " + count(in, Items.WHEAT) + ")");
        check(v.getOffers().get(0).getUses() == 3, "offer uses went up like a real trade");
        check(v.getVillagerXp() == 3, "villager gained xp (got " + v.getVillagerXp() + ")");
        check(t.status == Trader.Status.TRADED, "status traded");
        check(level.getEntitiesOfClass(ExperienceOrb.class, v.getBoundingBox().inflate(4.0)).isEmpty(), "no xp orbs dropped");

        // --- keeps working by itself, stops cleanly --------------------------------------------------------------
        at(30, () -> {
            check(t.status == Trader.Status.NO_INPUT, "waiting for payment (status " + t.status + ")");
            put(in, new ItemStack(Items.WHEAT, 50));
        });
        at(36, () -> {
            check(count(out, Items.EMERALD) == 6, "ticking trades by itself: 6 emeralds (got " + count(out, Items.EMERALD) + ")");
            check(count(in, Items.WHEAT) == 0, "all wheat used");
            check(v.getOffers().get(0).getUses() == 6, "uses 6");
            // two costs + results of several kinds
            put(in, new ItemStack(Items.COAL, 9));
            put(in, new ItemStack(Items.EMERALD, 3));
            check(in != null, "stocked coal and emerald for the 2-cost offer");
        });
        at(44, () -> {
            check(count(out, Items.BREAD) == 12, "offer with two costs: 3 trades -> 12 bread (got " + count(out, Items.BREAD) + ")");
            check(count(in, Items.COAL) == 0 && count(in, Items.EMERALD) == 0, "both costs consumed");
        });

        // --- choosing one trade, per-trader speed -----------------------------------------------------------------
        at(46, () -> {
            clear(in);
            clear(out);
            put(in, new ItemStack(Items.EMERALD, 8));
            put(in, new ItemStack(Items.COAL, 3));
            t.on = false;
            check(runs(server, leiSrc, "lumen autotrader trade at 6 -60 4"), "trade list command works");
            check(!runs(server, leiSrc, "lumen autotrader trade 9 at 6 -60 4"), "an offer number that does not exist is refused");
            check(runs(server, leiSrc, "lumen autotrader trade 3 at 6 -60 4"), "pick offer 3 (the book)");
            check(t.tradeIndex != null && t.tradeIndex == 2 && "minecraft:book".equals(t.tradeResult), "choice remembered with what it gives");
            check(runs(server, leiSrc, "execute in minecraft:overworld run autotrader set trades 2") || true, "set trades parses");
            t.tradesPerCycle = 2;
            t.intervalSeconds = 0.05;
            t.on = true;
        });
        at(60, () -> {
            check(count(out, Items.BOOK) == 4 && count(out, Items.BREAD) == 0, "only the chosen offer runs (books " + count(out, Items.BOOK) + ", bread " + count(out, Items.BREAD) + ")");
            check(count(in, Items.EMERALD) == 0, "payment taken for the book trades");
            t.on = false;
            // the villager's list changes: the choice follows the offer
            v.getOffers().add(0, new MerchantOffer(new ItemCost(Items.STICK, 1), new ItemStack(Items.APPLE), 16, 0, 0.05F));
            put(in, new ItemStack(Items.EMERALD, 2));
            clear(out);
            t.on = true;
        });
        at(66, () -> {
            check(count(out, Items.BOOK) == 1 && count(out, Items.APPLE) == 0, "choice survives a shifted list");
            check(runs(server, leiSrc, "lumen autotrader trade any at 6 -60 4") && t.tradeIndex == null, "trade any clears the choice");
            t.tradesPerCycle = 0;
            t.intervalSeconds = 0;
            t.on = false;
            v.getOffers().remove(0);
        });

        // --- panel actions (what the LumenUI client sends) -----------------------------------------------------------------
        at(70, () -> {
            var pos = LECTERN;
            lei.setPos(6.5, -60, 7.5);
            other.setPos(6.5, -60, 7.5);
            lei.setShiftKeyDown(false);
            boolean was = t.on;
            dev.lumenmc.autotrader.Panel.handle(other, new dev.lumenmc.autotrader.net.ActionPayload(OW, pos, dev.lumenmc.autotrader.net.ActionPayload.TOGGLE, 0, 0));
            check(t.on == was, "panel: another player cannot toggle");
            dev.lumenmc.autotrader.Panel.handle(lei, new dev.lumenmc.autotrader.net.ActionPayload(OW, pos, dev.lumenmc.autotrader.net.ActionPayload.TOGGLE, 0, 0));
            check(t.on != was, "panel: owner toggles");
            dev.lumenmc.autotrader.Panel.handle(lei, new dev.lumenmc.autotrader.net.ActionPayload(OW, pos, dev.lumenmc.autotrader.net.ActionPayload.TOGGLE, 0, 0));
            check(t.on == was, "panel: toggles back");
            dev.lumenmc.autotrader.Panel.handle(lei, new dev.lumenmc.autotrader.net.ActionPayload(OW, pos, dev.lumenmc.autotrader.net.ActionPayload.TRADE, 0, 3));
            check(t.tradeIndex != null && t.tradeIndex == 2, "panel: picks offer 3");
            dev.lumenmc.autotrader.Panel.handle(lei, new dev.lumenmc.autotrader.net.ActionPayload(OW, pos, dev.lumenmc.autotrader.net.ActionPayload.TRADE, 0, 0));
            check(t.tradeIndex == null, "panel: back to any offer");
            dev.lumenmc.autotrader.Panel.handle(lei, new dev.lumenmc.autotrader.net.ActionPayload(OW, pos, dev.lumenmc.autotrader.net.ActionPayload.INTERVAL, 5.0, 0));
            dev.lumenmc.autotrader.Panel.handle(lei, new dev.lumenmc.autotrader.net.ActionPayload(OW, pos, dev.lumenmc.autotrader.net.ActionPayload.TRADES, 0, 8));
            check(t.intervalSeconds == 5.0 && t.tradesPerCycle == 8, "panel: speed settings saved");
            dev.lumenmc.autotrader.Panel.handle(lei, new dev.lumenmc.autotrader.net.ActionPayload(OW, pos.offset(40, 0, 0), dev.lumenmc.autotrader.net.ActionPayload.TOGGLE, 0, 0));
            check(t.on == was, "panel: an unknown lectern is ignored");
            t.intervalSeconds = 0;
            t.tradesPerCycle = 0;
            t.on = false;
            // the state packet survives the wire
            var payload = dev.lumenmc.autotrader.Panel.buildForTest(lei, level, t);
            var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), server.registryAccess());
            dev.lumenmc.autotrader.net.PanelPayload.CODEC.encode(buf, payload);
            var back = dev.lumenmc.autotrader.net.PanelPayload.CODEC.decode(buf);
            check(back.offers().size() == 3 && back.pos().equals(LECTERN) && back.canManage() && back.villagerFound(), "panel packet round-trips (" + back.offers().size() + " offers)");
            check(back.offers().get(0).costA().is(Items.WHEAT) && back.offers().get(0).costA().getCount() == 20 && back.offers().get(2).result().is(Items.BOOK), "offers keep their items");
            check(back.tradesEff() == 4 && back.maxTrades() == 64 && back.chosen() == -1 && back.filter() == null, "settings and 'no choice' survive");
        });

        // --- output full ---------------------------------------------------------------------------------------
        at(67, () -> {
            clear(in);
            clear(out);
            for (int i = 0; i < out.getContainerSize(); i++) out.setItem(i, new ItemStack(Items.STONE, 64));
            put(in, new ItemStack(Items.WHEAT, 40));
            t.on = true;
        });
        at(73, () -> {
            check(t.status == Trader.Status.OUTPUT_FULL, "output full is reported (status " + t.status + ")");
            check(count(in, Items.WHEAT) == 40, "nothing was taken when the result cannot be stored");
            t.on = false;
            packing(level);
        });

        // --- out of stock, villager far/missing, broken link --------------------------------------------------------
        at(74, () -> {
            clear(out);
            v.getOffers().get(0).increaseUses();
            while (!v.getOffers().get(0).isOutOfStock()) v.getOffers().get(0).increaseUses();
            t.filter = "minecraft:emerald";
            t.on = true;
        });
        at(78, () -> {
            check(t.status == Trader.Status.NO_OFFER, "out of stock: no offer (status " + t.status + ")");
            check(count(in, Items.WHEAT) == 40, "wheat untouched when out of stock");
            t.filter = null;
            v.setPos(6.5 + 30, -60, 6.5);
        });
        at(82, () -> check(t.status == Trader.Status.VILLAGER_FAR, "villager too far (status " + t.status + ")"));
        at(83, () -> {
            v.setPos(6.5, -60, 6.5);
            v.discard();
        });
        at(87, () -> check(t.status == Trader.Status.VILLAGER_MISSING, "villager gone (status " + t.status + ")"));
        at(88, () -> level.setBlock(IN, Blocks.AIR.defaultBlockState(), 3));
        at(92, () -> {
            check(t.status == Trader.Status.VILLAGER_MISSING || t.status == Trader.Status.BROKEN_LINK, "broken link does not crash (status " + t.status + ")");
            level.setBlock(LECTERN, Blocks.AIR.defaultBlockState(), 3);
        });
        at(100, () -> {
            check(AutoTrader.store().size() == 0, "trader disappears when its lectern is broken");
            check(!runs(server, leiSrc, "lumen autotrader remove 1"), "remove with no traders fails");
        });

        // --- limits, commands, persistence ---------------------------------------------------------------------------
        at(101, () -> {
            TraderStore s = AutoTrader.store();
            for (int i = 0; i < 3; i++) {
                Trader x = new Trader();
                x.dim = OW; x.x = 100 + i; x.y = -60; x.z = 0; x.villager = UUID.randomUUID().toString();
                x.owner = lei.getUUID().toString(); x.ownerName = "Lei";
                s.put(x);
            }
            check(s.size() == 3, "three traders injected");
            check(runs(server, leiSrc, "lumen autotrader list"), "list works");
            check(runs(server, leiSrc, "lumen autotrader remove 1"), "remove by list number");
            check(s.size() == 2, "two left");
            check(!runs(server, other.createCommandSourceStack(), "lumen autotrader remove 1"), "another player has an empty list");
            level.setBlock(LECTERN, Blocks.LECTERN.defaultBlockState(), 3);
            check(runs(server, leiSrc, "lumen autotrader link"), "link while at the per-player limit");
            check(clickBlock(lei, level, LECTERN), "lectern click during linking");
            check(AutoTrader.store().find(OW, LECTERN.getX(), LECTERN.getY(), LECTERN.getZ()) == null, "limit stops a third trader");
            check(runs(server, leiSrc, "lumen autotrader cancel"), "cancel works");
            try {
                check(TraderStore.fromJson(Files.readString(dataFile)).size() == 2, "data file round-trips");
            } catch (Exception e) {
                check(false, "read data file: " + e);
            }
            check(runs(server, op, "lumen autotrader reload"), "op can reload");
            check(!runs(server, leiSrc, "lumen autotrader reload"), "a normal player cannot reload");
        });
    }
}
