package com.mistsmp.mod.network;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> client. Thrown tridents that are relics. The game doesn't send a thrown trident's item to
 * clients, so the server names them: sent when a player starts seeing one.
 * Wire format: VarInt count, then count times (VarInt entityId, String relicId).
 * New in mod 0.9.7; older mods don't register the channel, so the server never sends it to them.
 */
public record RelicProjectilesPayload(List<Entry> entries) implements CustomPacketPayload {

    public record Entry(int entityId, String relicId) {
    }

    private static final int MAX_ENTRIES = 256;

    public static final CustomPacketPayload.Type<RelicProjectilesPayload> TYPE =
            new CustomPacketPayload.Type<>(MistProtocol.id("relic_projectiles"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RelicProjectilesPayload> CODEC =
            CustomPacketPayload.codec(RelicProjectilesPayload::write, RelicProjectilesPayload::read);

    private static RelicProjectilesPayload read(RegistryFriendlyByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_ENTRIES) {
            throw new IllegalArgumentException("Too many relic projectiles: " + count);
        }
        List<Entry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            entries.add(new Entry(buf.readVarInt(), buf.readUtf(64)));
        }
        return new RelicProjectilesPayload(List.copyOf(entries));
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(entries.size());
        for (Entry entry : entries) {
            buf.writeVarInt(entry.entityId());
            buf.writeUtf(entry.relicId(), 64);
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}