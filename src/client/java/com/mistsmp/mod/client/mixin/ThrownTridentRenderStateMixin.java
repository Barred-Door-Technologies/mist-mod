package com.mistsmp.mod.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import com.mistsmp.mod.client.relic.RelicTridentState;

import net.minecraft.client.renderer.entity.state.ThrownTridentRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;

@Mixin(ThrownTridentRenderState.class)
abstract class ThrownTridentRenderStateMixin implements RelicTridentState {

    @Unique
    private final ItemStackRenderState mistsmp$relicModel = new ItemStackRenderState();

    @Override
    public ItemStackRenderState mistsmp$relicModel() {
        return mistsmp$relicModel;
    }
}