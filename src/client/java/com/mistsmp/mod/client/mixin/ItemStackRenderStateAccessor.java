package com.mistsmp.mod.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.renderer.item.ItemStackRenderState;

/** Reads the layers of an item render state, to find a point on the drawn model (relic particle sources). */
@Mixin(ItemStackRenderState.class)
public interface ItemStackRenderStateAccessor {

    @Accessor("layers")
    ItemStackRenderState.LayerRenderState[] mistsmp$layers();

    @Accessor("activeLayerCount")
    int mistsmp$activeLayerCount();
}