package com.mistsmp.mod.client.network;

import com.mistsmp.mod.client.lore.LoreBookScreen;
import com.mistsmp.mod.network.*;
import com.mistsmp.mod.network.RelicProjectilesPayload;
import lombok.extern.slf4j.Slf4j;

import com.mistsmp.mod.client.relic.RelicProjectiles;
import com.mistsmp.mod.client.relic.RelicSources;
import com.mistsmp.mod.client.waystone.WaystoneBlocks;
import com.mistsmp.mod.client.cosmetic.LoadoutCache;
import com.mistsmp.mod.client.cosmetic.particle.EmitterParticles;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ServerboundPlayChannelEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Handshake flow:
 *  1. The Mist plugin registers the mistsmp:hello channel when a player joins.
 *  2. When the client sees that registration, it sends HelloPayload. Servers that
 *     never register the channel never hear from this mod.
 *  3. The plugin replies with WelcomePayload, or disconnects outdated clients.
 *  4. The plugin then sends a full LoadoutsPayload snapshot, followed by deltas.
 */
@Slf4j(topic = "mistsmp")
public final class ClientNetworking {

    private ClientNetworking() {
    }

    public static void init() {
        PayloadTypeRegistry.serverboundPlay().register(HelloPayload.TYPE, HelloPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(WelcomePayload.TYPE, WelcomePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(LoadoutsPayload.TYPE, LoadoutsPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(RelicProjectilesPayload.TYPE, RelicProjectilesPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(WaystonesPayload.TYPE, WaystonesPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(EmittersPayload.TYPE, EmittersPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(LoreBookPayload.TYPE, LoreBookPayload.CODEC);

        // Step 2: only speak once the server has registered our channel.
        ServerboundPlayChannelEvents.REGISTER.register((listener, sender, client, channels) -> {
            if (channels.contains(HelloPayload.TYPE.id()) && ClientSession.markHelloSent()) {
                sender.sendPacket(new HelloPayload(MistProtocol.PROTOCOL_VERSION, modVersion()));
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(WelcomePayload.TYPE, (payload, context) -> {
            ClientSession.markWelcomed();
            log.info("Mist SMP server accepted client (server protocol {})", payload.serverProtocolVersion());
        });

        ClientPlayNetworking.registerGlobalReceiver(LoadoutsPayload.TYPE, (payload, context) -> {
            if (!ClientSession.isWelcomed()) {
                return;
            }
            LoadoutCache.apply(payload);
            log.info("Applied loadouts: replaceAll={}, entries={}", payload.replaceAll(), payload.entries().size());
        });

        ClientPlayNetworking.registerGlobalReceiver(RelicProjectilesPayload.TYPE, (payload, context) -> {
            if (ClientSession.isWelcomed()) {
                RelicProjectiles.apply(payload);
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(WaystonesPayload.TYPE, (payload, context) -> {
            if (ClientSession.isWelcomed()) {
                WaystoneBlocks.apply(payload);
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(EmittersPayload.TYPE, (payload, context) -> {
            if (ClientSession.isWelcomed()) {
                EmitterParticles.apply(payload);
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(LoreBookPayload.TYPE, (payload, context) -> {
            if (ClientSession.isWelcomed()) {
                context.client().gui.setScreen(new LoreBookScreen(payload));
            }
        });

        // Start every connection clean. DISCONNECT already resets, but if a dropped connection ever skips it, the
        // hello flag stays set and the client never answers the handshake again until the game restarts.
        ClientPlayConnectionEvents.INIT.register((listener, client) -> resetSession());
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> resetSession());
    }

    private static void resetSession() {
        ClientSession.reset();
        LoadoutCache.clear();
        RelicProjectiles.clear();
        RelicSources.clear();
        WaystoneBlocks.clear();
        EmitterParticles.clear();
    }

    private static String modVersion() {
        return FabricLoader.getInstance()
                .getModContainer("mistsmp")
                .map(container -> container.getMetadata().getVersion().getFriendlyString())
                .orElse("unknown");
    }
}