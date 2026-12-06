package com.mistsmp.mod.client.cosmetic.particle;

import java.io.Reader;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mistsmp.mod.client.network.ClientSession;
import com.mistsmp.mod.network.EmittersPayload;

import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Particles from blocks the server names (EmittersPayload), drawn by each client so the server sends none.
 * Each block names an emitter file in the resource pack, assets/mistsmp/emitters/<id>.json:
 *
 *   { "defaultColor": "#B98CFF", "maxDistance": 48, "particles": [ ...custom particle entries... ] }
 *
 * Entries use the custom particle format (docs/ASSETS.md); entries with a vanilla "type" are skipped.
 * Positions are measured from the bottom center of the block: "offset" moves the spawn point (x, up, z) and
 * "spread" with "shape" spreads it. A "$tint" color is the file's defaultColor.
 */
public final class EmitterParticles {

    private static final Logger LOGGER = LoggerFactory.getLogger("mistsmp");
    private static final String FOLDER = "emitters";
    private static final double DEFAULT_MAX_DISTANCE = 48.0;

    private record Emitter(List<ParticleSpec> specs, String color, double maxDistance) {
    }

    private static volatile Map<String, Emitter> emitters = Map.of();

    /** Packed position to emitter id, as the server last told us. */
    private static final Map<Long, String> BLOCKS = new ConcurrentHashMap<>();
    /** Live particles per block per entry, for maxAlive. */
    private static final Map<Long, Map<ParticleSpec, ArrayDeque<CosmeticParticle>>> ALIVE = new HashMap<>();
    private static ClientLevel lastLevel;

    private EmitterParticles() {
    }

    public static void init() {
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(
                Identifier.fromNamespaceAndPath("mistsmp", "emitter_particles"),
                (ResourceManagerReloadListener) EmitterParticles::reload);
    }

    /** Client thread. */
    public static void apply(EmittersPayload payload) {
        if (payload.replaceAll()) BLOCKS.clear();
        for (EmittersPayload.Emitter emitter : payload.added()) {
            BLOCKS.put(emitter.pos().asLong(), emitter.id());
        }
        for (BlockPos pos : payload.removed()) {
            BLOCKS.remove(pos.asLong());
        }
    }

    public static void clear() {
        BLOCKS.clear();
    }

    private static void reload(ResourceManager manager) {
        Map<String, Emitter> loaded = new HashMap<>();
        Map<Identifier, Resource> files = manager.listResources(FOLDER,
                path -> path.getNamespace().equals("mistsmp") && path.getPath().endsWith(".json"));
        for (Map.Entry<Identifier, Resource> file : files.entrySet()) {
            String path = file.getKey().getPath();
            String id = path.substring(FOLDER.length() + 1, path.length() - ".json".length());
            try (Reader reader = file.getValue().openAsReader()) {
                JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                String color = json.has("defaultColor") ? json.get("defaultColor").getAsString() : "#FFFFFF";
                double distance = json.has("maxDistance")
                        ? Math.max(8.0, Math.min(128.0, json.get("maxDistance").getAsDouble())) : DEFAULT_MAX_DISTANCE;
                List<ParticleSpec> specs = new ArrayList<>();
                if (json.has("particles") && json.get("particles").isJsonArray()) {
                    for (JsonElement entry : json.getAsJsonArray("particles")) {
                        ParticleSpec spec = entry.isJsonObject() ? ParticleSpec.parseEntry(entry.getAsJsonObject()) : null;
                        if (spec != null && spec.custom() != null) specs.add(spec);
                    }
                }
                loaded.put(id, new Emitter(List.copyOf(specs), color, distance));
            } catch (Exception e) {
                LOGGER.warn("Bad emitter file {}: {}", file.getKey(), e.getMessage());
            }
        }
        emitters = Map.copyOf(loaded);
        LOGGER.info("Loaded {} particle emitters: {}", loaded.size(), loaded.keySet());
    }

    public static void tick(Minecraft minecraft) {
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null || minecraft.isPaused() || !ClientSession.isWelcomed()) {
            return;
        }
        if (level != lastLevel) {
            ALIVE.clear();
            lastLevel = level;
        }
        if (BLOCKS.isEmpty()) return;

        // Same thinning vanilla applies to its own particles: Decreased drops about a third, Minimal drops all.
        ParticleStatus status = minecraft.options.particles().get();
        if (status == ParticleStatus.MINIMAL) return;

        Map<String, Emitter> known = emitters;
        Vec3 camera = minecraft.gameRenderer.mainCamera().position();
        RandomSource random = level.getRandom();
        long now = level.getGameTime();
        ALIVE.keySet().removeIf(packed -> !BLOCKS.containsKey(packed));

        BLOCKS.forEach((packed, id) -> {
            Emitter emitter = known.get(id);
            if (emitter == null || emitter.specs().isEmpty()) return;
            BlockPos pos = BlockPos.of(packed);
            Vec3 base = new Vec3(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            if (base.distanceToSqr(camera) > emitter.maxDistance() * emitter.maxDistance()) return;
            if (!level.isLoaded(pos)) return;
            for (ParticleSpec spec : emitter.specs()) {
                int count = rollCount(spec.perSecond(), random) * spec.burst();
                for (int i = 0; i < count; i++) {
                    if (status == ParticleStatus.DECREASED && random.nextInt(3) == 0) continue;
                    spawn(minecraft, level, packed, base, spec, emitter.color(), now, random);
                }
            }
        });
    }

    private static void spawn(Minecraft minecraft, ClientLevel level, long packed, Vec3 base, ParticleSpec spec,
                              String tint, long now, RandomSource random) {
        CustomParticleSpec custom = spec.custom();
        ArrayDeque<CosmeticParticle> alive = ALIVE.computeIfAbsent(packed, p -> new IdentityHashMap<>())
                .computeIfAbsent(spec, s -> new ArrayDeque<>());
        alive.removeIf(p -> p.gone(now));
        if (alive.size() >= custom.maxAlive()) return;

        List<TextureAtlasSprite> frames = ParticleSprites.resolve(custom.textures());
        if (frames.isEmpty()) return;

        Vec3 point = base.add(spec.offsetX(), spec.offsetY(), spec.offsetZ());
        Vec3 position = CosmeticParticles.aroundPoint(point, spec.shape(), spec.spread(), random);
        double xd = spec.velocityX() + (random.nextDouble() * 2 - 1) * custom.velocityRandomX();
        double yd = spec.velocityY() + (random.nextDouble() * 2 - 1) * custom.velocityRandomY();
        double zd = spec.velocityZ() + (random.nextDouble() * 2 - 1) * custom.velocityRandomZ();

        CosmeticParticle particle = new CosmeticParticle(level, position.x, position.y, position.z, xd, yd, zd,
                custom, frames, tint, null, now, random);
        alive.add(particle);
        minecraft.particleEngine.add(particle);
    }

    /** perSecond / 20 per tick, with the fraction rolled so low rates still spawn on average. */
    private static int rollCount(float perSecond, RandomSource random) {
        float perTick = perSecond / 20f;
        int whole = (int) perTick;
        return whole + (random.nextFloat() < perTick - whole ? 1 : 0);
    }
}