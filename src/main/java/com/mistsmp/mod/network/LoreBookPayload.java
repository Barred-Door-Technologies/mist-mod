package com.mistsmp.mod.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> client. Opens the lore book screen. The text is only held while the screen is open and is
 * never written to disk.
 * Wire format: Long bookId, String title, String body, String footer ("" for none).
 * New in mod 1.0.2. The server only sends it to clients that registered the channel, so the protocol
 * version is unchanged.
 */
public record LoreBookPayload(long bookId, String title, String body, String footer) implements CustomPacketPayload {

    public static final int MAX_TITLE = 64;
    public static final int MAX_BODY = 50_000;
    public static final int MAX_FOOTER = 256;

    public static final CustomPacketPayload.Type<LoreBookPayload> TYPE =
            new CustomPacketPayload.Type<>(MistProtocol.id("lore_book"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LoreBookPayload> CODEC =
            CustomPacketPayload.codec(LoreBookPayload::write, LoreBookPayload::read);

    private static LoreBookPayload read(RegistryFriendlyByteBuf buf) {
        return new LoreBookPayload(buf.readLong(), buf.readUtf(MAX_TITLE), buf.readUtf(MAX_BODY), buf.readUtf(MAX_FOOTER));
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeLong(bookId);
        buf.writeUtf(title, MAX_TITLE);
        buf.writeUtf(body, MAX_BODY);
        buf.writeUtf(footer, MAX_FOOTER);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}