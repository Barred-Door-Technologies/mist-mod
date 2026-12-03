package com.mistsmp.mod.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mistsmp.mod.client.relic.RelicEffects;
import com.mistsmp.mod.client.relic.RelicSources;
import net.minecraft.world.item.ItemDisplayContext;
import com.mistsmp.mod.client.relic.RelicGlint;
import com.mistsmp.mod.client.relic.RelicRenderState;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;

/** Remembers whether the item behind this render state is a relic, and flags it while it's submitted. */
@Mixin(ItemStackRenderState.class)
abstract class RelicRenderStateMixin implements RelicRenderState {

    @Unique
    private boolean mistsmp$relic;

    @Unique
    private boolean mistsmp$previousActive;

    @Unique
    private String mistsmp$relicId;

    @Unique
    private int mistsmp$ownerId = -1;

    @Unique
    private ItemDisplayContext mistsmp$context = ItemDisplayContext.NONE;

    @Override
    public void mistsmp$setRelicOwner(String relicId, int ownerId, ItemDisplayContext context) {
        mistsmp$relicId = relicId;
        mistsmp$ownerId = ownerId;
        mistsmp$context = context;
    }

    @Override
    public boolean mistsmp$isRelic() {
        return mistsmp$relic;
    }

    @Override
    public void mistsmp$setRelic(boolean relic) {
        mistsmp$relic = relic;
    }

    @Inject(method = "clear", at = @At("HEAD"))
    private void mistsmp$clearRelic(CallbackInfo ci) {
        mistsmp$relic = false;
        mistsmp$relicId = null;
        mistsmp$ownerId = -1;
        mistsmp$context = ItemDisplayContext.NONE;
    }

    @Inject(method = "submit", at = @At("HEAD"))
    private void mistsmp$beginRelic(PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, int outline, CallbackInfo ci) {
        mistsmp$previousActive = RelicGlint.setActive(mistsmp$relic);
        // Remember where this relic's particle source is drawn (third person only).
        if (mistsmp$relic && mistsmp$ownerId >= 0
                && (mistsmp$context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                || mistsmp$context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND)) {
            RelicEffects.Effects effects = RelicEffects.get(mistsmp$relicId);
            if (effects.heldSource() != null) {
                RelicSources.record((ItemStackRenderState) (Object) this, poseStack, mistsmp$ownerId,
                        mistsmp$context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND, effects);
            }
        }
    }

    @Inject(method = "submit", at = @At("RETURN"))
    private void mistsmp$endRelic(PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, int outline, CallbackInfo ci) {
        RelicGlint.setActive(mistsmp$previousActive);
    }
}