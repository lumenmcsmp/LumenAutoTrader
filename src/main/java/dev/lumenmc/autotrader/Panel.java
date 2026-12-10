package dev.lumenmc.autotrader;

import dev.lumenmc.autotrader.net.ActionPayload;
import dev.lumenmc.autotrader.net.PanelPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.trading.MerchantOffer;

import java.util.ArrayList;
import java.util.List;

/** Server half of the LumenUI panel: builds the state to show and applies what the player does there. */
public final class Panel {
    /** The player must be this close to the lectern (blocks) for the panel to act. */
    private static final double REACH = 16.0;

    private Panel() {}

    /** True if this player's client can show the panel (it has LumenUI and registered the receiver). */
    public static boolean available(ServerPlayer p) {
        return ServerPlayNetworking.canSend(p, PanelPayload.TYPE);
    }

    public static void open(ServerPlayer p, ServerLevel level, Trader t) {
        ServerPlayNetworking.send(p, build(p, level, t));
    }

    /** For the server test. */
    public static PanelPayload buildForTest(ServerPlayer p, ServerLevel level, Trader t) {
        return build(p, level, t);
    }

    static PanelPayload build(ServerPlayer p, ServerLevel level, Trader t) {
        Config c = AutoTrader.config();
        Villager v = level.hasChunkAt(new BlockPos(t.x, t.y, t.z)) ? Trading.villager(level, t) : null;
        List<PanelPayload.Offer> offers = new ArrayList<>();
        int chosen = -1;
        if (v != null) {
            for (MerchantOffer o : v.getOffers()) {
                offers.add(new PanelPayload.Offer(o.getCostA().copy(), o.getCostB().copy(), o.getResult().copy(), o.getUses(), o.getMaxUses()));
            }
            if (t.tradeIndex != null) chosen = Trading.chosenOffer(v.getOffers(), t);
        }
        return new PanelPayload(t.dim, new BlockPos(t.x, t.y, t.z), t.on, (t.on ? t.status : Trader.Status.OFF).name(),
                AutoTrader.canManage(p, t), t.ownerName, t.traded,
                t.intervalSeconds, c.intervalTicks(t.intervalSeconds) / 20.0, c.minIntervalSeconds,
                t.tradesPerCycle, c.tradesPerCycle(t.tradesPerCycle), c.maxTradesPerCycle,
                chosen, t.filter, v != null, t.compress, t.inputs().size(), t.outputs().size(), t.hasShulkers, offers);
    }

    /** Applies a panel action (server thread) and answers with the fresh state. */
    public static void handle(ServerPlayer p, ActionPayload a) {
        if (!(p.level() instanceof ServerLevel level) || !level.dimension().identifier().toString().equals(a.dim())) return;
        Trader t = AutoTrader.store().find(a.dim(), a.pos().getX(), a.pos().getY(), a.pos().getZ());
        if (t == null) return;
        double r = REACH + 0.5;
        if (p.distanceToSqr(a.pos().getX() + 0.5, a.pos().getY() + 0.5, a.pos().getZ() + 0.5) > r * r) return;
        if (a.action() != ActionPayload.REFRESH) {
            if (!AutoTrader.canManage(p, t)) return;
            switch (a.action()) {
                case ActionPayload.TOGGLE -> AutoTrader.setOn(p, level, t, !t.on);
                case ActionPayload.TRADE -> AutoTrader.applyTrade(level, t, a.integer());
                case ActionPayload.INTERVAL -> {
                    double d = a.decimal();
                    t.intervalSeconds = Double.isNaN(d) ? 0 : Math.max(0, Math.min(3600, d));
                    AutoTrader.save();
                }
                case ActionPayload.TRADES -> {
                    t.tradesPerCycle = Math.max(0, Math.min(1000, a.integer()));
                    AutoTrader.save();
                }
                case ActionPayload.ADD_INPUT -> AutoTrader.startAdd(p, t, "input");
                case ActionPayload.ADD_OUTPUT -> AutoTrader.startAdd(p, t, "output");
                case ActionPayload.ADD_SHULKERS -> AutoTrader.startAdd(p, t, "shulkers");
                case ActionPayload.CLEAR_EXTRAS -> AutoTrader.clearExtrasOf(t);
                case ActionPayload.COMPRESS -> AutoTrader.setCompressFor(t, a.integer() != 0);
                case ActionPayload.REMOVE -> {
                    AutoTrader.store().remove(t);
                    AutoTrader.save();
                    return; // the panel closes itself
                }
                default -> { }
            }
        }
        ServerPlayNetworking.send(p, build(p, level, t));
    }
}
