package com.mistsmp.mod.client.cosmetic.follower;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mistsmp.mod.client.cosmetic.def.CosmeticDefinition;
import com.mistsmp.mod.client.cosmetic.particle.ParticleSpec;
import com.mistsmp.mod.client.cosmetic.particle.Range;

import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/**
 * A layered follower: separate parts that animate on their own, drawn together, plus one-shot actions
 * on a random timer. Read from the "layers" and "actions" lists of a FOLLOWER definition. A definition
 * without "layers" is an ordinary flipbook follower and this returns null for it.
 *
 * {
 *   "layers": [
 *     { "frames": ["mistsmp:cosmetic/follower/dragon_body"] },
 *     { "frames": [...], "frameTicks": 1, "play": "loop" },
 *     { "frames": [...], "frameTicks": 1, "play": "walking", "restFrames": [0, 5] },
 *     { "frames": [...], "frameTicks": 1, "play": "random", "intervalTicks": [100, 300] }
 *   ],
 *   "actions": [
 *     { "frames": [...], "frameTicks": 1, "intervalTicks": [1200, 2400], "requires": "idle",
 *       "emitters": [ { "tick": 28, "pos": [8, 8, 13], "dir": [0, 0.1, 1], "strength": 0.5 } ],
 *       "particles": [ { "type": "minecraft:flame", "perTick": 4, "speed": 0.16, "spreadDegrees": 10 } ] }
 *   ]
 * }
 *
 * Layer play modes:
 *   loop     always plays; its clock never stops, not even during an action
 *   walking  plays while the follower itself moves; when it stops, finishes the step until a restFrames frame
 *   random   holds frame 0, plays once every intervalTicks [min, max] (picked at random each time)
 *
 * Every layer model holds only its own parts, already posed, so all layers share one transform.
 * Emitter positions are model pixels (16 = one block), the same space as the model files.
 */
public record FollowerAnimation(List<Layer> layers, List<Action> actions) {

    private static final Logger LOGGER = LoggerFactory.getLogger("mistsmp");

    public enum Play {
        LOOP, WALKING, RANDOM;

        static Play parse(String value) {
            if (value == null) return LOOP;
            try {
                return valueOf(value.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                LOGGER.warn("Unknown follower layer play mode {}; using loop", value);
                return LOOP;
            }
        }
    }

    public record Layer(List<Identifier> frames, int frameTicks, Play play, Set<Integer> restFrames,
                        int minInterval, int maxInterval) {

        /** Ticks for one full pass through the frames. */
        int length() {
            return frames.size() * frameTicks;
        }
    }

    /** A point the action's particles come from on one tick: model pixels, a direction, and a 0-1 strength. */
    public record Emitter(Vec3 position, Vec3 direction, float strength) {
    }

    /** One particle type an action's emitters spawn: how many per tick, how fast, and the cone it spreads in. */
    public record Jet(ParticleSpec particle, float perTick, float speed, float spreadDegrees) {
    }

    public record Action(List<Identifier> frames, int frameTicks, int minInterval, int maxInterval,
                         boolean requiresIdle, Map<Integer, Emitter> emitters, List<Jet> jets) {

        int length() {
            return frames.size() * frameTicks;
        }
    }

    /** @return the layered setup for this definition, or null if it has no "layers". */
    public static FollowerAnimation from(CosmeticDefinition definition) {
        JsonObject raw = definition.raw();
        if (!raw.has("layers") || !raw.get("layers").isJsonArray()) {
            return null;
        }
        List<Layer> layers = new ArrayList<>();
        for (JsonElement element : raw.getAsJsonArray("layers")) {
            if (!element.isJsonObject()) continue;
            try {
                Layer layer = parseLayer(element.getAsJsonObject());
                if (layer != null) layers.add(layer);
            } catch (RuntimeException e) {
                LOGGER.warn("Bad follower layer in {}: {}", definition.id(), e.getMessage());
            }
        }
        if (layers.isEmpty()) {
            LOGGER.warn("Follower {} has a layers list with no usable layer; showing it as a still model", definition.id());
            return null;
        }

        List<Action> actions = new ArrayList<>();
        if (raw.has("actions") && raw.get("actions").isJsonArray()) {
            for (JsonElement element : raw.getAsJsonArray("actions")) {
                if (!element.isJsonObject()) continue;
                try {
                    Action action = parseAction(element.getAsJsonObject());
                    if (action != null) actions.add(action);
                } catch (RuntimeException e) {
                    LOGGER.warn("Bad follower action in {}: {}", definition.id(), e.getMessage());
                }
            }
        }
        LOGGER.info("Layered follower {}: {} layers, {} actions", definition.id(), layers.size(), actions.size());
        return new FollowerAnimation(List.copyOf(layers), List.copyOf(actions));
    }

    private static Layer parseLayer(JsonObject json) {
        List<Identifier> frames = frames(json);
        if (frames.isEmpty()) return null;
        Set<Integer> rest = new HashSet<>();
        if (json.has("restFrames") && json.get("restFrames").isJsonArray()) {
            for (JsonElement element : json.getAsJsonArray("restFrames")) {
                int index = element.getAsInt();
                if (index >= 0 && index < frames.size()) rest.add(index);
            }
        }
        if (rest.isEmpty()) rest.add(0);
        Range interval = Range.parse(json.get("intervalTicks"), new Range(100, 300), 1, 72000);
        return new Layer(List.copyOf(frames), Math.max(1, intOr(json, "frameTicks", 1)),
                Play.parse(stringOr(json, "play", null)), Set.copyOf(rest),
                (int) interval.min(), (int) interval.max());
    }

    private static Action parseAction(JsonObject json) {
        List<Identifier> frames = frames(json);
        if (frames.isEmpty()) return null;
        Range interval = Range.parse(json.get("intervalTicks"), new Range(1200, 2400), 20, 720000);
        boolean requiresIdle = !"always".equalsIgnoreCase(stringOr(json, "requires", "idle"));

        Map<Integer, Emitter> emitters = new HashMap<>();
        if (json.has("emitters") && json.get("emitters").isJsonArray()) {
            for (JsonElement element : json.getAsJsonArray("emitters")) {
                if (!element.isJsonObject()) continue;
                JsonObject e = element.getAsJsonObject();
                Vec3 direction = vec3(e, "dir", new Vec3(0, 0, 1));
                direction = direction.lengthSqr() < 1.0E-6 ? new Vec3(0, 0, 1) : direction.normalize();
                float strength = Math.max(0f, Math.min(1f, floatOr(e, "strength", 1f)));
                emitters.put(intOr(e, "tick", 0), new Emitter(vec3(e, "pos", new Vec3(8, 8, 8)), direction, strength));
            }
        }

        List<Jet> jets = new ArrayList<>();
        if (json.has("particles") && json.get("particles").isJsonArray()) {
            for (JsonElement element : json.getAsJsonArray("particles")) {
                if (!element.isJsonObject()) continue;
                JsonObject p = element.getAsJsonObject();
                ParticleSpec spec = ParticleSpec.parseEntry(p);
                if (spec == null || spec.custom() != null) continue;   // vanilla particle types only
                jets.add(new Jet(spec,
                        clamp(floatOr(p, "perTick", 2f), 0f, 16f),
                        clamp(floatOr(p, "speed", 0.1f), 0f, 1f),
                        clamp(floatOr(p, "spreadDegrees", 10f), 0f, 90f)));
            }
        }
        return new Action(List.copyOf(frames), Math.max(1, intOr(json, "frameTicks", 1)),
                (int) interval.min(), (int) interval.max(), requiresIdle, Map.copyOf(emitters), List.copyOf(jets));
    }

    private static List<Identifier> frames(JsonObject json) {
        List<Identifier> frames = new ArrayList<>();
        if (json.has("frames") && json.get("frames").isJsonArray()) {
            for (JsonElement frame : json.getAsJsonArray("frames")) {
                Identifier id = frame.isJsonPrimitive() ? Identifier.tryParse(frame.getAsString()) : null;
                if (id != null) frames.add(id);
            }
        }
        return frames;
    }

    private static Vec3 vec3(JsonObject json, String key, Vec3 fallback) {
        if (!json.has(key) || !json.get(key).isJsonArray()) return fallback;
        JsonArray array = json.getAsJsonArray(key);
        if (array.size() < 3) return fallback;
        return new Vec3(array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble());
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int intOr(JsonObject json, String key, int fallback) {
        try {
            return json.has(key) && json.get(key).isJsonPrimitive() ? json.get(key).getAsInt() : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static float floatOr(JsonObject json, String key, float fallback) {
        try {
            return json.has(key) && json.get(key).isJsonPrimitive() ? json.get(key).getAsFloat() : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String stringOr(JsonObject json, String key, String fallback) {
        return json.has(key) && json.get(key).isJsonPrimitive() ? json.get(key).getAsString() : fallback;
    }
}
