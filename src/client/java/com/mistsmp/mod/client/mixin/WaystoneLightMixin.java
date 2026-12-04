package com.mistsmp.mod.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mistsmp.mod.client.waystone.WaystoneBlocks;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockModelLighter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A waystone's lodestone is still a solid block to the light engine, so the light stored at its position is
 * dark. Faces that touch it now get drawn (WaystoneSectionRegionMixin) and would sample that darkness, so at a
 * waystone the light of the block above (the waystone's light block) is used instead.
 */
@Mixin(BlockModelLighter.Cache.class)
abstract class WaystoneLightMixin {

    @ModifyReturnValue(method = "getLightCoords", at = @At("RETURN"))
    private int mistsmp$waystoneLight(int light, BlockState state, BlockAndTintGetter level, BlockPos pos) {
        if (!WaystoneBlocks.contains(pos)) {
            return light;
        }
        return ((BlockModelLighter.Cache) (Object) this).getLightCoords(state, level, pos.above());
    }
}