package com.mistsmp.mod.client.waystone;

import java.util.function.Predicate;

import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

/** The waxed copper grate model, drawing nothing where the grate is a waystone (see WaystoneBlocks). */
final class HiddenWaystoneModel extends WrapperBlockStateModel {

    HiddenWaystoneModel(BlockStateModel wrapped) {
        super(wrapped);
    }

    @Override
    public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state,
                          RandomSource random, Predicate<Direction> cullTest) {
        if (WaystoneBlocks.contains(pos)) {
            return;
        }
        super.emitQuads(emitter, level, pos, state, random, cullTest);
    }

    /** No shared geometry for a hidden grate, so a cached mesh of a visible one is never reused for it. */
    @Override
    public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        return WaystoneBlocks.contains(pos) ? null : super.createGeometryKey(level, pos, state, random);
    }
}