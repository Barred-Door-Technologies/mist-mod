package com.mistsmp.mod.client.relic;

import com.mistsmp.mod.client.config.MistSettings;

import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Mist wisps and the occasional gold spark around relics that players are holding or wearing.
 * Client-side only, like cosmetic particles: every client spawns what it sees, with no packets.
 *
 * Same skip rules as cosmetic particles: players further than 48 blocks, invisible players,
 * spectators, other players while the K toggle is off, and your own relics in first person.
 * Vanilla's Particles setting still applies on top. A Bag of Holding only shows them while collecting.
 */
public final class RelicParticles {

    public static final SimpleParticleType WISP = FabricParticleTypes.simple();
    public static final SimpleParticleType SPARK = FabricParticleTypes.simple();

    private static final double MAX_DISTANCE = 48.0;

    /** Height of each worn slot as a fraction of the player's height, and how far from the center it sits. */
    private static final EquipmentSlot[] WORN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final double[] WORN_HEIGHT = {0.92, 0.62, 0.38, 0.06};
    private static final double[] WORN_RADIUS = {0.3, 0.32, 0.28, 0.26};

    private RelicParticles() {
    }

    public static void init() {
        Registry.register(BuiltInRegistries.PARTICLE_TYPE, Identifier.fromNamespaceAndPath("mistsmp", "relic_wisp"), WISP);
        Registry.register(BuiltInRegistries.PARTICLE_TYPE, Identifier.fromNamespaceAndPath("mistsmp", "relic_spark"), SPARK);
        ParticleProviderRegistry.getInstance().register(WISP, RelicParticle::wisp);
        ParticleProviderRegistry.getInstance().register(SPARK, RelicParticle::spark);
    }

    public static void tick(Minecraft minecraft) {
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null || minecraft.isPaused()) return;

        Vec3 camera = minecraft.gameRenderer.mainCamera().position();
        boolean firstPerson = minecraft.options.getCameraType().isFirstPerson();
        boolean showOthers = MistSettings.get().showOtherPlayersParticles();
        RandomSource random = level.getRandom();

        for (AbstractClientPlayer player : level.players()) {
            boolean self = player == minecraft.player;
            if (self ? firstPerson : !showOthers) continue;
            if (player.isInvisible() || player.isSpectator()) continue;
            if (player.position().distanceToSqr(camera) > MAX_DISTANCE * MAX_DISTANCE) continue;

            double yaw = Math.toRadians(player.yBodyRot);
            // The player's right-hand side, and the direction they face.
            double rightX = -Math.cos(yaw);
            double rightZ = -Math.sin(yaw);
            double forwardX = -Math.sin(yaw);
            double forwardZ = Math.cos(yaw);
            double height = player.getBbHeight();
            boolean mainIsRight = player.getMainArm() == HumanoidArm.RIGHT;
            double mainSide = mainIsRight ? 1.0 : -1.0;
            long gameTime = level.getGameTime();

            emitHand(level, random, player.getMainHandItem(), player, mainSide, !mainIsRight, gameTime, rightX, rightZ, forwardX, forwardZ, height);
            emitHand(level, random, player.getOffhandItem(), player, -mainSide, mainIsRight, gameTime, rightX, rightZ, forwardX, forwardZ, height);

            for (int i = 0; i < WORN.length; i++) {
                ItemStack worn = player.getItemBySlot(WORN[i]);
                if (!RelicItems.showsEffects(worn)) continue;
                double angle = random.nextDouble() * Math.PI * 2;
                double radius = WORN_RADIUS[i];
                emit(level, random, RelicEffects.get(RelicItems.relicId(worn)), 0.0,
                        player.getX() + Math.cos(angle) * radius,
                        player.getY() + height * WORN_HEIGHT[i] + (random.nextDouble() - 0.5) * 0.15,
                        player.getZ() + Math.sin(angle) * radius);
            }
        }
    }

    private static void emitHand(ClientLevel level, RandomSource random, ItemStack stack, AbstractClientPlayer player, double side,
                                 boolean leftHand, long gameTime,
                                 double rightX, double rightZ, double forwardX, double forwardZ, double height) {
        if (!RelicItems.showsEffects(stack)) return;
        RelicEffects.Effects effects = RelicEffects.get(RelicItems.relicId(stack));
        // The relic's own source point, where it was last drawn. Falls back to the hand when the holder
        // wasn't drawn (behind the camera, or the relic has no source point).
        Vec3 source = effects.heldSource() != null ? RelicSources.get(player.getId(), leftHand, gameTime) : null;
        if (source != null) {
            emit(level, random, effects, 0.04, source.x, source.y, source.z);
            return;
        }
        double x = player.getX() + rightX * 0.38 * side + forwardX * 0.12;
        double y = player.getY() + height * 0.42;
        double z = player.getZ() + rightZ * 0.38 * side + forwardZ * 0.12;
        emit(level, random, effects, 0.0,
                x + (random.nextDouble() - 0.5) * 0.15,
                y + (random.nextDouble() - 0.5) * 0.25,
                z + (random.nextDouble() - 0.5) * 0.15);
    }

    /** spread: random offset around the point, in blocks (a small cloud around a source point). */
    private static void emit(ClientLevel level, RandomSource random, RelicEffects.Effects effects, double spread,
                             double x, double y, double z) {
        x += (random.nextDouble() - 0.5) * spread * 2;
        y += (random.nextDouble() - 0.5) * spread * 2;
        z += (random.nextDouble() - 0.5) * spread * 2;
        if (roll(effects.wispsPerSecond(), random)) {
            RelicParticle.styleNextWisp(effects.wispColor(), effects.wispSize());
            try {
                level.addParticle(WISP, x, y, z,
                        (random.nextDouble() - 0.5) * 0.01, 0.008 + random.nextDouble() * 0.008, (random.nextDouble() - 0.5) * 0.01);
            } finally {
                RelicParticle.clearStyle();
            }
        }
        if (roll(effects.sparksPerSecond(), random)) {
            level.addParticle(SPARK, x, y, z,
                    (random.nextDouble() - 0.5) * 0.06, 0.03 + random.nextDouble() * 0.04, (random.nextDouble() - 0.5) * 0.06);
        }
    }

    /** True on average perSecond times a second. */
    private static boolean roll(float perSecond, RandomSource random) {
        return random.nextFloat() < perSecond / 20F;
    }
}