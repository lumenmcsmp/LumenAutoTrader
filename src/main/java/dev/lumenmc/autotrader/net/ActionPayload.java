package dev.lumenmc.autotrader.net;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** C2S: something the player did in the panel. The server re-checks ownership and distance every time. */
public record ActionPayload(String dim, BlockPos pos, int action, double decimal, int integer) implements CustomPacketPayload {
    public static final Type<ActionPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("lumenautotrader", "action_v2"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ActionPayload> CODEC = StreamCodec.of(
            (b, p) -> {
                b.writeUtf(p.dim);
                b.writeBlockPos(p.pos);
                b.writeVarInt(p.action);
                b.writeDouble(p.decimal);
                b.writeVarInt(p.integer);
            },
            b -> new ActionPayload(b.readUtf(), b.readBlockPos(), b.readVarInt(), b.readDouble(), b.readVarInt()));

    public static final int REFRESH = 0, TOGGLE = 1, TRADE = 2, INTERVAL = 3, TRADES = 4, REMOVE = 5, COMPRESS = 6, ADD_INPUT = 7, ADD_OUTPUT = 8, ADD_SHULKERS = 9, CLEAR_EXTRAS = 10;

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
