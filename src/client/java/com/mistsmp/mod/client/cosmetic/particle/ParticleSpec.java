package com.mistsmp.mod.client.cosmetic.particle;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mistsmp.mod.client.cosmetic.def.CosmeticDefinition;

import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

/**
 * One entry of a definition's "particles" list.
 *
 * {
 *   "type": "minecraft:dust",   any vanilla particle that needs no extra data, plus dust and entity_effect (colored)
 *   "color": "#7A3CFF",         hex, or "$tint" to use the cosmetic's tint parameter (supporter title color)
 *   "size": 0.7,                dust only, 0.01 to 4
 *   "perSecond": 5,             spawn rate (fractions work: 0.5 = one every 2 seconds)
 *   "spread": 0.18,             blocks; how far from the anchor a particle can appear
 *   "area": "body",             body, feet, head, face, back, wings, legs, hand; omitted = the slot's default (CosmeticParticles)
 *   "velocity": [0, 0.02, 0],   blocks per tick; vanilla adds its own drift to some particles
 *   "when": "always",           always, moving, sprinting, flying, idle
 *   "burst": 1,                 how many spawn together each time one is due (1 to 8)
 *   "offset": [0, 0, 0],        blocks; shifts the spawn point, relative to the player's body: [right, up, forward]
 *   "shape": "random"           random, ring, sphere, column (see CosmeticParticles)
 * }
 *
 * An entry with "texture" or "textures" instead of "type" is a custom particle drawn from the resource
 * pack; its extra fields are in {@link CustomParticleSpec}.
 *
 * Any slot's definition can have particles. They spawn only while that slot's cosmetic is showing
 * (CosmeticVisibility); followers spawn around the follower, every other slot around the player.
 */
public record ParticleSpec(
        ParticleType<?> type,
        Integer color,
        boolean useTint,
        float size,
        float perSecond,
        float spread,
        Area area,
        double velocityX,
        double velocityY,
        double velocityZ,
        CosmeticDefinition.AnimateWhen when,
        int burst,
        double offsetX,
        double offsetY,
        double offsetZ,
        Shape shape,
        CustomParticleSpec custom
) {

    private static final Logger LOGGER = LoggerFactory.getLogger("mistsmp");
    private static final int DEFAULT_COLOR = 0xFFFFFF;

    public enum Area {
        BODY, FEET, HEAD, FACE, BACK, WINGS, LEGS, HAND, HAT;

        /** @return null when missing or unknown; the spawner then uses the slot's default area. */
        static Area parse(String value) {
            if (value == null) return null;
            try {
                return valueOf(value.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                LOGGER.warn("Unknown particle area {}; using the slot's default", value);
                return null;
            }
        }
    }

    public enum Shape {
        RANDOM, RING, SPHERE, COLUMN;

        static Shape parse(String value) {
            if (value == null) return RANDOM;
            try {
                return valueOf(value.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return RANDOM;
            }
        }
    }

    /** @return the particle to spawn, using tint ("#RRGGBB" param) when the color is "$tint". */
    public ParticleOptions options(String tint) {
        int rgb = color != null ? color : DEFAULT_COLOR;
        if (useTint) {
            Integer parsed = parseColor(tint);
            if (parsed != null) rgb = parsed;
        }
        if (type == ParticleTypes.DUST) {
            return new DustParticleOptions(rgb, size);
        }
        if (type == ParticleTypes.ENTITY_EFFECT) {
            return ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, 0xFF000000 | rgb);
        }
        return (SimpleParticleType) type;
    }

    public static List<ParticleSpec> listFrom(CosmeticDefinition definition) {
        JsonObject raw = definition.raw();
        if (!raw.has("particles") || !raw.get("particles").isJsonArray()) {
            return List.of();
        }
        List<ParticleSpec> specs = new ArrayList<>();
        JsonArray list = raw.getAsJsonArray("particles");
        for (JsonElement element : list) {
            if (!element.isJsonObject()) continue;
            try {
                ParticleSpec spec = parse(element.getAsJsonObject());
                if (spec != null) specs.add(spec);
            } catch (Exception e) {
                LOGGER.warn("Bad particle entry in {}: {}", definition.id(), e.getMessage());
            }
        }
        return List.copyOf(specs);
    }

    /**
     * Parses one entry outside a "particles" list (follower action emitters use this).
     * @return the entry, or null if it's unusable (logged)
     */
    public static ParticleSpec parseEntry(JsonObject p) {
        try {
            return parse(p);
        } catch (Exception e) {
            LOGGER.warn("Bad particle entry: {}", e.getMessage());
            return null;
        }
    }

    private static ParticleSpec parse(JsonObject p) {
        ParticleType<?> type = null;
        CustomParticleSpec custom = null;
        if (p.has("texture") || p.has("textures")) {
            custom = CustomParticleSpec.parse(p);
            if (custom == null) {
                LOGGER.warn("Custom particle entry names no usable texture; skipping it");
                return null;
            }
        } else {
            String typeName = stringOr(p, "type", "minecraft:dust");
            Identifier typeId = Identifier.tryParse(typeName);
            type = typeId == null ? null : BuiltInRegistries.PARTICLE_TYPE.getValue(typeId);
            boolean supported = type == ParticleTypes.DUST || type == ParticleTypes.ENTITY_EFFECT || type instanceof SimpleParticleType;
            if (type == null || !supported) {
                LOGGER.warn("Particle type {} is not supported by this mod version; skipping it", typeName);
                return null;
            }
        }

        String colorText = stringOr(p, "color", null);
        boolean useTint = "$tint".equalsIgnoreCase(colorText);
        Integer color = useTint ? null : parseColor(colorText);

        double[] velocity = {0, 0, 0};
        if (p.has("velocity") && p.get("velocity").isJsonArray()) {
            JsonArray v = p.getAsJsonArray("velocity");
            for (int i = 0; i < Math.min(3, v.size()); i++) {
                velocity[i] = clamp(v.get(i).getAsFloat(), -1f, 1f);
            }
        }

        double[] offset = {0, 0, 0};
        if (p.has("offset") && p.get("offset").isJsonArray()) {
            JsonArray o = p.getAsJsonArray("offset");
            for (int i = 0; i < Math.min(3, o.size()); i++) {
                offset[i] = clamp(o.get(i).getAsFloat(), -3f, 3f);
            }
        }

        return new ParticleSpec(
                type,
                color,
                useTint,
                clamp(floatOr(p, "size", 1f), 0.01f, 4f),
                clamp(floatOr(p, "perSecond", 4f), 0f, 40f),
                clamp(floatOr(p, "spread", 0.3f), 0f, 3f),
                Area.parse(stringOr(p, "area", null)),
                velocity[0], velocity[1], velocity[2],
                CosmeticDefinition.AnimateWhen.parse(stringOr(p, "when", null)),
                (int) clamp(floatOr(p, "burst", 1f), 1f, 8f),
                offset[0], offset[1], offset[2],
                Shape.parse(stringOr(p, "shape", null)),
                custom);
    }

    static Integer parseColor(String text) {
        if (text == null) return null;
        String hex = text.trim();
        if (hex.startsWith("#")) hex = hex.substring(1);
        if (hex.length() != 6) return null;
        try {
            return Integer.parseInt(hex, 16);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float floatOr(JsonObject obj, String key, float fallback) {
        try {
            return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsFloat() : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String stringOr(JsonObject obj, String key, String fallback) {
        return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsString() : fallback;
    }
}