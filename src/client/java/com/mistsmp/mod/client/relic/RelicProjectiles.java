package com.mistsmp.mod.client.relic;

import java.util.LinkedHashMap;
import java.util.Map;

import com.mistsmp.mod.network.RelicProjectilesPayload;

/**
 * Which thrown tridents are relics, by entity id, as the server tells us (RelicProjectilesPayload).
 * Entity ids aren't reused within a session, so entries are only dropped when the list gets long or on
 * disconnect. Client thread only.
 */
public final class RelicProjectiles {

    private static final int MAX = 512;

    private static final Map<Integer, String> RELICS = new LinkedHashMap<>(64, 0.75F, false) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, String> eldest) {
            return size() > MAX;
        }
    };

    private RelicProjectiles() {
    }

    public static void apply(RelicProjectilesPayload payload) {
        for (RelicProjectilesPayload.Entry entry : payload.entries()) {
            RELICS.put(entry.entityId(), entry.relicId());
        }
    }

    /** The relic id of this thrown trident, or null. */
    public static String get(int entityId) {
        return RELICS.get(entityId);
    }

    public static void clear() {
        RELICS.clear();
    }
}