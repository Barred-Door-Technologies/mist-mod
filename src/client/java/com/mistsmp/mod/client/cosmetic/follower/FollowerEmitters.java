package com.mistsmp.mod.client.cosmetic.follower;

import com.mistsmp.mod.client.config.MistSettings;
import com.mistsmp.mod.client.cosmetic.LoadoutCache;
import com.mistsmp.mod.cosmetic.CosmeticSlot;
import com.mistsmp.mod.cosmetic.EquippedCosmetic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Spawns an action's particles from a point on the follower's model (the dragon's mouth), aimed the way
 * the model points on that tick.
 *
 * The emitter's model-pixel position goes through the same transform the renderer draws the model with:
 * centered on pixel (8,8,8), scaled, turned by the follower's yaw, placed at its position. The
 * definition's own placement and motion (bob, spin) are not applied, so emitters suit followers without them.
 *
 * Same visibility rules as other cosmetic particles: not for invisible or spectating owners, not beyond
 * 48 blocks, and other players' only while the K toggle shows them. Unlike body particles, your own
 * follower's show in first person too, since they come from the follower, not from around the camera.
 */
final class FollowerEmitters {

    private static final double MAX_DISTANCE = 48.0;
    private static final double PIXEL = 1.0 / 16.0;

    private FollowerEmitters() {
    }

    static void emit(FollowerTracker.State state, FollowerAnimationState.Burst burst) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null || minecraft.isPaused() || state.position == null) return;
        if (state.owner == null || state.owner.isInvisible() || state.owner.isSpectator()) return;
        boolean self = state.owner == minecraft.player;
        if (!self && !MistSettings.get().showOtherPlayersParticles()) return;
        Vec3 camera = minecraft.gameRenderer.mainCamera().position();
        if (state.position.distanceToSqr(camera) > MAX_DISTANCE * MAX_DISTANCE) return;

        // Same rotation as FollowerRenderer: rotateDegrees(Axis.YP, -yaw).
        double radians = Math.toRadians(-state.yaw);
        double cos = Math.cos(radians);
        double sin = Math.sin(radians);
        float scale = state.settings.scale();

        FollowerAnimation.Emitter emitter = burst.emitter();
        Vec3 local = emitter.position().subtract(8, 8, 8).scale(scale * PIXEL);
        Vec3 origin = state.position.add(rotate(local, cos, sin));
        Vec3 direction = rotate(emitter.direction(), cos, sin);

        EquippedCosmetic equipped = LoadoutCache.getEquipped(state.owner.getUUID(), CosmeticSlot.FOLLOWER);
        String tint = equipped == null ? null : equipped.param("tint");
        RandomSource random = level.getRandom();

        for (FollowerAnimation.Jet jet : burst.action().jets()) {
            float wanted = jet.perTick() * emitter.strength();
            int count = (int) wanted + (random.nextFloat() < wanted - (int) wanted ? 1 : 0);
            double spread = Math.toRadians(jet.spreadDegrees());
            ParticleOptions options = jet.particle().options(tint);
            for (int i = 0; i < count; i++) {
                Vec3 velocity = new Vec3(
                        direction.x + random.nextGaussian() * spread,
                        direction.y + random.nextGaussian() * spread,
                        direction.z + random.nextGaussian() * spread).normalize().scale(jet.speed());
                level.addParticle(options, origin.x, origin.y, origin.z, velocity.x, velocity.y, velocity.z);
            }
        }
    }

    private static Vec3 rotate(Vec3 v, double cos, double sin) {
        return new Vec3(v.x * cos + v.z * sin, v.y, -v.x * sin + v.z * cos);
    }
}
