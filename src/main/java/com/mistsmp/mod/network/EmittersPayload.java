package com.mistsmp.mod.network;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> client. Blocks in the player's current world that give off particles, each with the name of its
 * emitter file (assets/mistsmp/emitters/<id>.json in the resource pack), for the mod to draw. Spawn wards are
 * the first user; anything else the plugin wants to make sparkle can use it with a new emitter file.
 * replaceAll is set on the first message after welcome and after a world change; later messages add (or change
 * the emitter of) and remove single blocks.
 * Wire format: Boolean replaceAll; VarInt added count, then (VarInt x, VarInt y, VarInt z, String id) each;
 * VarInt removed count, then (VarInt x, VarInt y, VarInt z) each.
 * New in mod 0.9.9.
 */
public record EmittersPayload(boolean replaceAll, List<Emitter> added, List<BlockPos> removed)
        implements CustomPacketPayload {

    public record Emitter(BlockPos pos, String id) {
    }

    private static final int MAX_ENTRIES = 4096;
    private static final int MAX_ID_LENGTH = 64;

    public static final CustomPacketPayload.Type<EmittersPayload> TYPE =
            new CustomPacketPayload.Type<>(MistProtocol.id("emitters"));

    public static final StreamCodec<RegistryFriendlyByteBuf, EmittersPayload> CODEC =
            CustomPacketPayload.codec(EmittersPayload::write, EmittersPayload::read);

    private static EmittersPayload read(RegistryFriendlyByteBuf buf) {
        boolean replaceAll = buf.readBoolean();
        int count = readCount(buf);
        List<Emitter> added = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            added.add(new Emitter(readPos(buf), buf.readUtf(MAX_ID_LENGTH)));
        }
        count = readCount(buf);
        List<BlockPos> removed = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            removed.add(readPos(buf));
        }
        return new EmittersPayload(replaceAll, List.copyOf(added), List.copyOf(removed));
    }

    private static int readCount(RegistryFriendlyByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_ENTRIES) {
            throw new IllegalArgumentException("Too many emitters: " + count);
        }
        return count;
    }

    private static BlockPos readPos(RegistryFriendlyByteBuf buf) {
        return new BlockPos(buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeBoolean(replaceAll);
        buf.writeVarInt(added.size());
        for (Emitter emitter : added) {
            writePos(buf, emitter.pos());
            buf.writeUtf(emitter.id(), MAX_ID_LENGTH);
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