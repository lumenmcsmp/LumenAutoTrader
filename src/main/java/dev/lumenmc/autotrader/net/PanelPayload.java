package dev.lumenmc.autotrader.net;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** S2C: everything the LumenUI panel shows about one auto-trader. Only sent to clients that registered a receiver (those with LumenUI). */
public record PanelPayload(String dim, BlockPos pos, boolean on, String status, boolean canManage, String owner, long traded,
                           double intervalOwn, double intervalEff, double minInterval,
                           int tradesOwn, int tradesEff, int maxTrades, int chosen, String filter,
                           boolean villagerFound, boolean compress, int inChests, int outChests, boolean shulkers, List<Offer> offers) implements CustomPacketPayload {
    public static final Type<PanelPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("lumenautotrader", "panel_v2"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PanelPayload> CODEC = StreamCodec.of(PanelPayload::write, PanelPayload::read);

    /** One villager offer as shown in the panel. */
    public record Offer(ItemStack costA, ItemStack costB, ItemStack result, int uses, int maxUses) {}

    private static void write(RegistryFriendlyByteBuf b, PanelPayload p) {
        b.writeUtf(p.dim);
        b.writeBlockPos(p.pos);
        b.writeBoolean(p.on);
        b.writeUtf(p.status);
        b.writeBoolean(p.canManage);
        b.writeUtf(p.owner == null ? "" : p.owner);
        b.writeLong(p.traded);
        b.writeDouble(p.intervalOwn);
        b.writeDouble(p.intervalEff);
        b.writeDouble(p.minInterval);
        b.writeVarInt(p.tradesOwn);
        b.writeVarInt(p.tradesEff);
        b.writeVarInt(p.maxTrades);
        b.writeVarInt(p.chosen + 1);
        b.writeUtf(p.filter == null ? "" : p.filter);
        b.writeBoolean(p.villagerFound);
        b.writeBoolean(p.compress);
        b.writeVarInt(p.inChests);
        b.writeVarInt(p.outChests);
        b.writeBoolean(p.shulkers);
        b.writeVarInt(p.offers.size());
        for (Offer o : p.offers) {
            ItemStack.OPTIONAL_STREAM_CODEC.encode(b, o.costA);
            ItemStack.OPTIONAL_STREAM_CODEC.encode(b, o.costB);
            ItemStack.OPTIONAL_STREAM_CODEC.encode(b, o.result);
            b.writeVarInt(o.uses);
            b.writeVarInt(o.maxUses);
        }
    }

    private static PanelPayload read(RegistryFriendlyByteBuf b) {
        String dim = b.readUtf();
        BlockPos pos = b.readBlockPos();
        boolean on = b.readBoolean();
        String status = b.readUtf();
        boolean canManage = b.readBoolean();
        String owner = b.readUtf();
        long traded = b.readLong();
        double iOwn = b.readDouble();
        double iEff = b.readDouble();
        double iMin = b.readDouble();
        int tOwn = b.readVarInt();
        int tEff = b.readVarInt();
        int tMax = b.readVarInt();
        int chosen = b.readVarInt() - 1;
        String filter = b.readUtf();
        boolean found = b.readBoolean();
        boolean compress = b.readBoolean();
        int inChests = b.readVarInt();
        int outChests = b.readVarInt();
        boolean shulkers = b.readBoolean();
        int n = Math.min(b.readVarInt(), 64);
        List<Offer> offers = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            ItemStack a = ItemStack.OPTIONAL_STREAM_CODEC.decode(b);
            ItemStack c = ItemStack.OPTIONAL_STREAM_CODEC.decode(b);
            ItemStack r = ItemStack.OPTIONAL_STREAM_CODEC.decode(b);
            offers.add(new Offer(a, c, r, b.readVarInt(), b.readVarInt()));
        }
        return new PanelPayload(dim, pos, on, status, canManage, owner, traded, iOwn, iEff, iMin, tOwn, tEff, tMax, chosen,
                filter.isEmpty() ? null : filter, found, compress, inChests, outChests, shulkers, offers);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
