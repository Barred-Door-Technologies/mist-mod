package com.mistsmp.mod.client.cosmetic.particle;

import java.io.Reader;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mistsmp.mod.client.network.ClientSession;
import com.mistsmp.mod.client.waystone.WaystoneBlocks;

import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Particles around waystones, drawn by each client for the waystones it knows about (WaystoneBlocks), so the
 * server sends none. The look comes from the resource pack, assets/mistsmp/waystone/particles.json:
 *
 *   { "defaultColor": "#B98CFF", "particles": [ ...entries in the cosmetic particle format... ] }
 *
 * Entries use the same fields as cosmetic particles (docs/ASSETS.md). Positions are measured from the
 * bottom center of the waystone's base block: "offset" moves the spawn point (x, up, z) and "spread" with "shape" spreads
 * it. A "$tint" color is the owner's Waystone Colors pick, or defaultColor when there is none.
 */
public final class WaystoneParticles {

    private static final Logger LOGGER = LoggerFactory.getLogger("mistsmp");
    private static final Identifier FILE = Identifier.fromNamespaceAndPath("mistsmp", "waystone/particles.json");
    private static final double MAX_DISTANCE = 32.0;

    private static volatile List<ParticleSpec> specs = List.of();
    private static volatile String defaultColor = "#B98CFF";

    /** Live particles per waystone per entry, for maxAlive. */
    private static final Map<Long, Map<ParticleSpec, ArrayDeque<CosmeticParticle>>> ALIVE = new HashMap<>();
    private static ClientLevel lastLevel;

    private WaystoneParticles() {
    }

    public static void init() {
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(
                Identifier.fromNamespaceAndPath("mistsmp", "waystone_particles"),
                (ResourceManagerReloadListener) WaystoneParticles::reload);
    }

    private static void reload(ResourceManager manager) {
        List<ParticleSpec> loaded = new ArrayList<>();
        String color = "#B98CFF";
        Resource file = manager.getResource(FILE).orElse(null);
        if (file != null) {
            try (Reader reader = file.openAsReader()) {
                JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                if (json.has("defaultColor")) color = json.get("defaultColor").getAsString();
                if (json.has("particles") && json.get("particles").isJsonArray()) {
                    for (JsonElement entry : json.getAsJsonArray("particles")) {
                        ParticleSpec spec = entry.isJsonObject() ? ParticleSpec.parseEntry(entry.getAsJsonObject()) : null;
                        if (spec != null && spec.custom() != null) loaded.add(spec);
                    }
                }
            } catch (Exception e) {
                LOGGER.warn("Bad waystone particle file {}: {}", FILE, e.getMessage());
            }
        }
        specs = List.copyOf(loaded);
        defaultColor = color;
        LOGGER.info("Loaded {} waystone particle entries", loaded.size());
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
        List<ParticleSpec> entries = specs;
        if (entries.isEmpty()) return;

        // Same thinning vanilla applies to its own particles: Decreased drops about a third, Minimal drops all.
        ParticleStatus status = minecraft.options.particles().get();
        if (status == ParticleStatus.MINIMAL) return;

        Vec3 camera = minecraft.gameRenderer.mainCamera().position();
        RandomSource random = level.getRandom();
        long now = level.getGameTime();
        ALIVE.keySet().removeIf(packed -> !WaystoneBlocks.contains(BlockPos.of(packed)));

        WaystoneBlocks.forEach((pos, tint) -> {
            Vec3 base = new Vec3(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            if (base.distanceToSqr(camera) > MAX_DISTANCE * MAX_DISTANCE) return;
            if (!level.isLoaded(pos)) return;
            String color = tint != null && !tint.isEmpty() ? tint : defaultColor;
            for (ParticleSpec spec : entries) {
                int count = rollCount(spec.perSecond(), random) * spec.burst();
                for (int i = 0; i < count; i++) {
                    if (status == ParticleStatus.DECREASED && random.nextInt(3) == 0) continue;
                    spawn(minecraft, level, pos, base, spec, color, now, random);
                }
            }
        });
    }

    private static void spawn(Minecraft minecraft, ClientLevel level, BlockPos pos, Vec3 base, ParticleSpec spec,
                              String tint, long now, RandomSource random) {
        CustomParticleSpec custom = spec.custom();
        ArrayDeque<CosmeticParticle> alive = ALIVE.computeIfAbsent(pos.asLong(), p -> new IdentityHashMap<>())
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