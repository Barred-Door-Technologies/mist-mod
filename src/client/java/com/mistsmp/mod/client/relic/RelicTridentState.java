package com.mistsmp.mod.client.relic;

import net.minecraft.client.renderer.item.ItemStackRenderState;

/** Added to ThrownTridentRenderState: the relic's thrown model, empty for a normal trident. */
public interface RelicTridentState {

    ItemStackRenderState mistsmp$relicModel();
}