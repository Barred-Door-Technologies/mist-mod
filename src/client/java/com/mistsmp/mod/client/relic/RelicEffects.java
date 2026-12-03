package com.mistsmp.mod.client.relic;

import java.io.Reader;
import java.util.HashMap;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

/**
 * Per-relic effects from the resource pack (mod 0.9.7), so a new relic's look needs no mod release.
 *
 * File: assets/mistsmp/relics/<relic id>.json. Every field is optional; a relic with no file, or a field left
 * out, keeps the default (pale mist and gold sparks at the hand, vanilla thrown trident).
 * <pre>
 * {
 *   "particles": {
 *     "wisp":  { "color": "#A5CEF2", "size": 0.6, "perSecond": 1.6 },
 *     "spark": { "perSecond": 0.25 },
 *     "source": { "held": [0.70, 0.70, 0.5], "throwing": [0.30, 0.30, 0.5] }
 *   },
 *   "thrownModel": "mistsmp:poseidons_fork_thrown"
 * }
 * </pre>
 * source: where on the held item the particles start, as a fraction of the item model's bounds (0 to 1 on
 * each axis). "held" is for the normal model, "throwing" for the model shown while charging a throw. Without
 * it particles start at the hand. thrownModel: an item model drawn in place of a thrown trident.
 */
public final class RelicEffects {

    private static final Logger LOGGER = LoggerFactory.getLogger("mistsmp");
    private static final String FOLDER = "relics";

    public record Effects(float @Nullable [] wispColor, float wispSize, float wispsPerSecond, float sparksPerSecond,
                          float @Nullable [] heldSource, float @Nullable [] throwingSource,
                          @Nullable Identifier thrownModel) {
    }

    public static final Effects DEFAULT = new Effects(null, 1.0F, 1.2F, 0.25F, null, null, null);

    private static volatile Map<String, Effects> effects = Map.of();

    private RelicEffects() {
    }

    public static void init() {
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(
                Identifier.fromNamespaceAndPath("mistsmp", "relic_effects"),
                (ResourceManagerReloadListener) RelicEffects::reload);
    }

    /** This relic's effects, or the defaults. */
    public static Effects get(@Nullable String relicId) {
        if (relicId == null) return DEFAULT;
        Effects found = effects.get(relicId);
        return found != null ? found : DEFAULT;
    }

    private static void reload(ResourceManager manager) {
        Map<String, Effects> loaded = new HashMap<>();
        Map<Identifier, Resource> files = manager.listResources(FOLDER,
                path -> path.getNamespace().equals("mistsmp") && path.getPath().endsWith(".json"));
        for (Map.Entry<Identifier, Resource> file : files.entrySet()) {
            String path = file.getKey().getPath();
            String id = path.substring(FOLDER.length() + 1, path.length() - ".json".length());
            try (Reader reader = file.getValue().openAsReader()) {
                loaded.put(id, parse(JsonParser.parseReader(reader).getAsJsonObject()));
            } catch (Exception e) {
                LOGGER.warn("Bad relic effects file {}: {}. Using the default look.", file.getKey(), e.getMessage());
            }
        }
        effects = Map.copyOf(loaded);
        LOGGER.info("Loaded effects for {} relics: {}", loaded.size(), loaded.keySet());
    }

    private static Effects parse(JsonObject json) {
        float[] color = null;
        float size = DEFAULT.wispSize();
        float wisps = DEFAULT.wispsPerSecond();
        float sparks = DEFAULT.sparksPerSecond();
        float[] held = null;
        float[] throwing = null;

        if (json.has("particles")) {
            JsonObject particles = json.getAsJsonObject("particles");
            if (particles.has("wisp")) {
                JsonObject wisp = particles.getAsJsonObject("wisp");
                if (wisp.has("color")) color = parseColor(wisp.get("color").getAsString());
                if (wisp.has("size")) size = clamp(wisp.get("size").getAsFloat(), 0.1F, 4.0F);
                if (wisp.has("perSecond")) wisps = clamp(wisp.get("perSecond").getAsFloat(), 0.0F, 10.0F);
            }
            if (particles.has("spark")) {
                JsonObject spark = particles.getAsJsonObject("spark");
                if (spark.has("perSecond")) sparks = clamp(spark.get("perSecond").getAsFloat(), 0.0F, 10.0F);
            }
            if (particles.has("source")) {
                JsonObject source = particles.getAsJsonObject("source");
                if (source.has("held")) held = vector(source.getAsJsonArray("held"));
                if (source.has("throwing")) throwing = vector(source.getAsJsonArray("throwing"));
            }
        }
        Identifier thrown = json.has("thrownModel") ? Identifier.parse(json.get("thrownModel").getAsString()) : null;
        return new Effects(color, size, wisps, sparks, held, throwing, thrown);
    }

    private static float[] vector(JsonArray array) {
        if (array.size() != 3) throw new IllegalArgumentException("source points need 3 numbers");
        return new float[]{array.get(0).getAsFloat(), array.get(1).getAsFloat(), array.get(2).getAsFloat()};
    }

    /** "#RRGGBB" to 0-1 floats. */
    private static float[] parseColor(String hex) {
        String digits = hex.startsWith("#") ? hex.substring(1) : hex;
        int rgb = Integer.parseInt(digits, 16);
        return new float[]{((rgb >> 16) & 0xFF) / 255F, ((rgb >> 8) & 0xFF) / 255F, (rgb & 0xFF) / 255F};
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}