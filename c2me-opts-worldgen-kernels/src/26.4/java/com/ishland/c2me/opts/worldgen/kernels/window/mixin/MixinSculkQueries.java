// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.window.mixin;

import com.ishland.c2me.opts.worldgen.kernels.window.SectionWindow;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.SculkSpreader;
import net.minecraft.world.level.block.SculkVeinBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = {SculkSpreader.ChargeCursor.class, SculkVeinBlock.class}, priority = 900, remap = false)
public abstract class MixinSculkQueries {
    @WrapOperation(method = {"update", "attemptPlaceSculk", "onDischarged"}, require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/LevelAccessor;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState c2me$readCursor(LevelAccessor world, BlockPos pos, Operation<BlockState> original) {
        return SectionWindow.query(world, pos, original);
    }

    @WrapOperation(method = {"hasSubstrateAccess", "getValidMovementPos", "isUnobstructed"}, require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/LevelAccessor;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private static BlockState c2me$readNeighbor(LevelAccessor world, BlockPos pos, Operation<BlockState> original) {
        return SectionWindow.query(world, pos, original);
    }
}
