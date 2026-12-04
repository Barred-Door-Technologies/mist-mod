package com.mistsmp.mod.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mistsmp.mod.client.waystone.WaystoneBlocks;

import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * While chunks are meshed, a lodestone that is a waystone reads as air. The lodestone isn't drawn, and the
 * blocks touching it draw their faces toward it instead of hiding them behind a full block, so nothing is
 * missing around the waystone model. Only the meshing copy of the world is affected; the real world, collision,
 * and mining still see the lodestone.
 */
@Mixin(RenderSectionRegion.class)
abstract class WaystoneSectionRegionMixin {

    @ModifyReturnValue(method = "getBlockState", at = @At("RETURN"))
    private BlockState mistsmp$waystoneIsAir(BlockState state, BlockPos pos) {
        return state.is(Blocks.LODESTONE) && WaystoneBlocks.contains(pos) ? Blocks.AIR.defaultBlockState() : state;
    }
}