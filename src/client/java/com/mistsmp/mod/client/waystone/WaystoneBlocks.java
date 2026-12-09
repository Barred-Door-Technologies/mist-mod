package com.mistsmp.mod.client.waystone;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

import com.mistsmp.mod.network.WaystonesPayload;

import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Waxed copper grates that are waystones, as the server tells us (WaystonesPayload), with each one's particle
 * color. Those grates aren't drawn and get no outline, so only the waystone model (a display entity the server
 * places on them) shows, and WaystoneParticles draws their particles. On the server they're still grates:
 * collision, mining, and drops are unchanged. A grate hides none of its neighbors' faces and lets light through,
 * so nothing next to an invisible waystone goes missing or dark, in any renderer.
 *
 * Read from the chunk meshing threads, so the map is concurrent.
 */
public final class WaystoneBlocks {

    private static final Identifier WAYSTONE_BASE = Identifier.withDefaultNamespace("waxed_copper_grate");

    /** Packed position to particle color ("" for the default). */
    private static final Map<Long, String> WAYSTONES = new ConcurrentHashMap<>();

    private WaystoneBlocks() {
    }

    public static void init() {
        // Every waxed copper grate model is wrapped; the wrapper draws nothing at a waystone and the grate elsewhere.
        ModelLoadingPlugin.register(context -> context.modifyBlockModelAfterBake().register((model, ctx) ->
                isWaystoneBase(ctx.state()) ? new HiddenWaystoneModel(model) : model));

        // A block-sized outline around an invisible block looks like a glitch; the model is the target.
        LevelRenderEvents.BEFORE_BLOCK_OUTLINE.register((context, outline) -> !lookingAtWaystone());
    }

    /**
     * Matched by registry id: since 26.x the copper blocks live in WeatheringCopperCollection sets on Blocks,
     * so there's no plain WAXED_COPPER_GRATE field to compare against.
     */
    private static boolean isWaystoneBase(BlockState state) {
        return WAYSTONE_BASE.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
    }

    public static boolean contains(BlockPos pos) {
        return !WAYSTONES.isEmpty() && WAYSTONES.containsKey(pos.asLong());
    }

    /** Each waystone and its particle color ("" for the default). Client thread. */
    public static void forEach(BiConsumer<BlockPos, String> action) {
        WAYSTONES.forEach((packed, color) -> action.accept(BlockPos.of(packed), color));
    }

    /** Client thread. */
    public static void apply(WaystonesPayload payload) {
        List<BlockPos> changed = new ArrayList<>();
        if (payload.replaceAll()) {
            for (long packed : WAYSTONES.keySet()) {
                changed.add(BlockPos.of(packed));
            }
            WAYSTONES.clear();
        }
        for (WaystonesPayload.Waystone waystone : payload.added()) {
            // A waystone already in the list is only getting a new color; its block doesn't need redrawing.
            if (WAYSTONES.put(waystone.pos().asLong(), waystone.color()) == null) changed.add(waystone.pos());
        }
        for (BlockPos pos : payload.removed()) {
            WAYSTONES.remove(pos.asLong());
            changed.add(pos);
        }
        redraw(changed);
    }

    public static void clear() {
        WAYSTONES.clear();
    }

    /** Rebuilds the chunk sections holding these blocks, so they're drawn (or not) under the new list. */
    private static void redraw(List<BlockPos> positions) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        for (BlockPos pos : positions) {
            BlockState state = level.getBlockState(pos);
            level.setBlocksDirty(pos, state, state);
        }
    }

    private static boolean lookingAtWaystone() {
        HitResult hit = Minecraft.getInstance().hitResult;
        return hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK
                && contains(block.getBlockPos());
    }
}