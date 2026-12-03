package com.mistsmp.mod.client.relic;

import java.util.HashMap;
import java.util.Map;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import com.mistsmp.mod.client.mixin.ItemStackRenderStateAccessor;
import com.mistsmp.mod.client.mixin.LayerRenderStateAccessor;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Where each held relic's particle source was last drawn, in world coordinates. Filled while held items are
 * submitted (RelicRenderStateMixin) and read by RelicParticles on the next tick. Only third person views count;
 * a source more than 3 blocks from its holder (the inventory screen's player preview) is ignored.
 * Client thread only.
 */
public final class RelicSources {

    private record Seen(Vec3 position, long gameTime) {
    }

    private static final Map<Long, Seen> SEEN = new HashMap<>();
    private static final double MAX_FROM_HOLDER = 3.0;

    private RelicSources() {
    }

    private static long key(int entityId, boolean leftHand) {
        return ((long) entityId << 1) | (leftHand ? 1 : 0);
    }

    /** Called at the start of ItemStackRenderState.submit for a held relic with a source point. */
    public static void record(ItemStackRenderState state, PoseStack poseStack, int ownerId, boolean leftHand,
                              RelicEffects.Effects effects) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        Entity owner = minecraft.level.getEntity(ownerId);
        if (owner == null) return;
        boolean throwing = owner instanceof LivingEntity living && living.isUsingItem();
        float[] fraction = throwing && effects.throwingSource() != null ? effects.throwingSource() : effects.heldSource();
        if (fraction == null) return;

        ItemStackRenderStateAccessor access = (ItemStackRenderStateAccessor) state;
        if (access.mistsmp$activeLayerCount() == 0) return;
        LayerRenderStateAccessor layer = (LayerRenderStateAccessor) access.mistsmp$layers()[0];

        // The model's bounds before the layer transform, then the source point inside them.
        Vector3fc[] corners = layer.mistsmp$extents().get();
        if (corners.length == 0) return;
        Vector3f min = new Vector3f(Float.MAX_VALUE);
        Vector3f max = new Vector3f(-Float.MAX_VALUE);
        for (Vector3fc corner : corners) {
            min.min(corner);
            max.max(corner);
        }
        Vector3f point = new Vector3f(
                min.x + (max.x - min.x) * fraction[0],
                min.y + (max.y - min.y) * fraction[1],
                min.z + (max.z - min.z) * fraction[2]);

        // The pose here is relative to the camera with world axes, the same as where the item is drawn.
        PoseStack.Pose pose = new PoseStack.Pose();
        pose.pose().set(poseStack.last().pose());
        layer.mistsmp$applyTransform(pose);
        Matrix4f matrix = pose.pose();
        point.mulPosition(matrix);

        Vec3 camera = minecraft.gameRenderer.mainCamera().position();
        Vec3 world = new Vec3(camera.x + point.x, camera.y + point.y, camera.z + point.z);
        if (world.distanceToSqr(owner.position().add(0, owner.getBbHeight() / 2, 0)) > MAX_FROM_HOLDER * MAX_FROM_HOLDER) {
            return;
        }
        SEEN.put(key(ownerId, leftHand), new Seen(world, minecraft.level.getGameTime()));
    }

    /** The source drawn for this holder and hand in the last two ticks, or null. */
    public static Vec3 get(int entityId, boolean leftHand, long gameTime) {
        Seen seen = SEEN.get(key(entityId, leftHand));
        return seen != null && gameTime - seen.gameTime() <= 2 ? seen.position() : null;
    }

    public static void clear() {
        SEEN.clear();
    }
}