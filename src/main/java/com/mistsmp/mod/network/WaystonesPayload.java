package com.mistsmp.mod.network;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> client. Lodestones that are waystones, in the player's current world, so the mod can stop drawing
 * them and only the waystone model shows. replaceAll is set on the first message after welcome and after a
 * world change; later messages add and remove single waystones.
 * Wire format: Boolean replaceAll, VarInt added count, then (VarInt x, VarInt y, VarInt z) each, then the
 * same for removed. New in mod 0.9.8; older mods don't register the channel, so the server never sends it.
 */
public record WaystonesPayload(boolean replaceAll, List<BlockPos> added, List<BlockPos> removed)
        implements CustomPacketPayload {

    private static final int MAX_ENTRIES = 4096;

    public static final CustomPacketPayload.Type<WaystonesPayload> TYPE =
            new CustomPacketPayload.Type<>(MistProtocol.id("waystones"));

    public static final StreamCodec<RegistryFriendlyByteBuf, WaystonesPayload> CODEC =
            CustomPacketPayload.codec(WaystonesPayload::write, WaystonesPayload::read);

    private static WaystonesPayload read(RegistryFriendlyByteBuf buf) {
        boolean replaceAll = buf.readBoolean();
        List<BlockPos> added = readPositions(buf);
        List<BlockPos> removed = readPositions(buf);
        return new WaystonesPayload(replaceAll, added, removed);
    }

    private static List<BlockPos> readPositions(RegistryFriendlyByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_ENTRIES) {
            throw new IllegalArgumentException("Too many waystones: " + count);
        }
        List<BlockPos> positions = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            positions.add(new BlockPos(buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));
        }
        return List.copyOf(positions);
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeBoolean(replaceAll);
        writePositions(buf, added);
        writePositions(buf, removed);
    }

    private static void writePositions(RegistryFriendlyByteBuf buf, List<BlockPos> positions) {
        buf.writeVarInt(positions.size());
        for (BlockPos pos : positions) {
            buf.writeVarInt(pos.getX());
            buf.writeVarInt(pos.getY());
            buf.writeVarInt(pos.getZ());
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
