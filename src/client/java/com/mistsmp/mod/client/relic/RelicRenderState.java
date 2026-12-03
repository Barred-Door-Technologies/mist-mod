package com.mistsmp.mod.client.relic;

import net.minecraft.world.item.ItemDisplayContext;

/** Added to ItemStackRenderState by RelicRenderStateMixin. */
public interface RelicRenderState {

    boolean mistsmp$isRelic();

    void mistsmp$setRelic(boolean relic);

    /** Which relic, who is holding it (entity id, or -1), and how it's shown. Set with mistsmp$setRelic. */
    void mistsmp$setRelicOwner(String relicId, int ownerId, ItemDisplayContext context);
}