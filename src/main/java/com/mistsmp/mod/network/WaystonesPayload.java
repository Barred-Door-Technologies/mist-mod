package com.mistsmp.mod.network;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> client. Lodestones that are waystones, in the player's current world, with each one's particle
 * color, so the mod can stop drawing them (only the waystone model shows) and draw their particles.
 * replaceAll is set on the first message after welcome and after a world change; later messages add, recolor
 * (an add for a waystone already known), and remove single waystones.
 * Wire format: Boolean replaceAll; VarInt added count, then (VarInt x, VarInt y, VarInt z, String color) each,
 * color "#RRGGBB" or "" for the default; VarInt removed count, then (VarInt x, VarInt y, VarInt z) each.
 * New in mod 0.9.8 (protocol 4).
 */
public record WaystonesPayload(boolean replaceAll, List<Waystone> added, List<BlockPos> removed)
        implements CustomPacketPayload {

    public record Waystone(BlockPos pos, String color) {
    }

    private static final int MAX_ENTRIES = 4096;

    public static final CustomPacketPayload.Type<WaystonesPayload> TYPE =
            new CustomPacketPayload.Type<>(MistProtocol.id("waystones"));

    public static final StreamCodec<RegistryFriendlyByteBuf, WaystonesPayload> CODEC =
            CustomPacketPayload.codec(WaystonesPayload::write, WaystonesPayload::read);

    private static WaystonesPayload read(RegistryFriendlyByteBuf buf) {
        boolean replaceAll = buf.readBoolean();
        int count = readCount(buf);
        List<Waystone> added = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            added.add(new Waystone(readPos(buf), buf.readUtf(16)));
        }
        count = readCount(buf);
        List<BlockPos> removed = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            removed.add(readPos(buf));
        }
        return new WaystonesPayload(replaceAll, List.copyOf(added), List.copyOf(removed));
    }

    private static int readCount(RegistryFriendlyByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_ENTRIES) {
            throw new IllegalArgumentException("Too many waystones: " + count);
        }
        return count;
    }

    private static BlockPos readPos(RegistryFriendlyByteBuf buf) {
        return new BlockPos(buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeBoolean(replaceAll);
        buf.writeVarInt(added.size());
        for (Waystone waystone : added) {
            writePos(buf, waystone.pos());
            buf.writeUtf(waystone.color(), 16);
        }
        buf.writeVarInt(removed.size());
        for (BlockPos pos : removed) {
            writePos(buf, pos);
        }
    }

    private static void writePos(RegistryFriendlyByteBuf buf, BlockPos pos) {
        buf.writeVarInt(pos.getX());
        buf.writeVarInt(pos.getY());
        buf.writeVarInt(pos.getZ());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}