package com.mistsmp.mod.client.mixin;

import java.util.function.Supplier;

import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.item.ItemStackRenderState;

/**
 * A layer's display transform and the corners of its quads. ItemStackRenderState.visitExtents uses the same
 * two: applyTransform, then the extents, gives the drawn model's corners.
 */
@Mixin(ItemStackRenderState.LayerRenderState.class)
public interface LayerRenderStateAccessor {

    @Invoker("applyTransform")
    void mistsmp$applyTransform(PoseStack.Pose pose);

    @Accessor("extents")
    Supplier<Vector3fc[]> mistsmp$extents();
}