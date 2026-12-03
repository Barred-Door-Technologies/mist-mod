package com.mistsmp.mod.client.mixin;

import java.util.HashMap;
import java.util.Map;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mistsmp.mod.client.cosmetic.CosmeticModels;
import com.mistsmp.mod.client.relic.RelicEffects;
import com.mistsmp.mod.client.relic.RelicProjectiles;
import com.mistsmp.mod.client.relic.RelicRenderState;
import com.mistsmp.mod.client.relic.RelicTridentState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ThrownTridentRenderer;
import net.minecraft.client.renderer.entity.state.ThrownTridentRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Thrown relic tridents show the relic's own model (its effects file's "thrownModel") instead of the vanilla
 * trident. The server says which thrown tridents are relics (RelicProjectiles). The model is drawn with the
 * same two turns vanilla uses, so it is built with its head toward -Y and the spot the trident flies from
 * on (8, 8, 8). Enchanted relics keep their gold relic glint. A thrown trident has no name tag, so nothing else is lost
 * by skipping the vanilla submit.
 */
@Mixin(ThrownTridentRenderer.class)
abstract class ThrownTridentRendererMixin {

    @Unique
    private static final Map<Identifier, ItemStack> PLAIN = new HashMap<>();

    @Unique
    private static final Map<Identifier, ItemStack> GLINT = new HashMap<>();

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/projectile/arrow/ThrownTrident;Lnet/minecraft/client/renderer/entity/state/ThrownTridentRenderState;F)V",
            at = @At("TAIL"))
    private void mistsmp$extractRelic(ThrownTrident entity, ThrownTridentRenderState state, float partialTicks, CallbackInfo ci) {
        ItemStackRenderState model = ((RelicTridentState) state).mistsmp$relicModel();
        model.clear();
        String relicId = RelicProjectiles.get(entity.getId());
        if (relicId == null) return;
        Identifier thrown = RelicEffects.get(relicId).thrownModel();
        if (thrown == null || !CosmeticModels.has(thrown)) return;
        ItemStack stack = (state.isFoil ? GLINT : PLAIN).computeIfAbsent(thrown, id -> {
            ItemStack s = new ItemStack(Items.TRIDENT);
            s.set(DataComponents.ITEM_MODEL, id);
            if (state.isFoil) s.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            return s;
        });
        Minecraft.getInstance().getItemModelResolver()
                .updateForTopItem(model, stack, ItemDisplayContext.NONE, entity.level(), null, entity.getId());
        // Gold relic glint instead of the purple one, like relics in hand.
        ((RelicRenderState) model).mistsmp$setRelic(true);
    }

    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/ThrownTridentRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("HEAD"), cancellable = true)
    private void mistsmp$submitRelic(ThrownTridentRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
                                     CameraRenderState camera, CallbackInfo ci) {
        ItemStackRenderState model = ((RelicTridentState) state).mistsmp$relicModel();
        if (model.isEmpty()) return;
        poseStack.pushPose();
        poseStack.rotateDegrees(Axis.YP, state.yRot - 90.0F);
        poseStack.rotateDegrees(Axis.ZP, state.xRot + 90.0F);
        model.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        poseStack.popPose();
        ci.cancel();
    }
}