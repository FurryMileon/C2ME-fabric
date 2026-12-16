// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.window.mixin;

import com.ishland.c2me.opts.worldgen.kernels.window.SectionWindow;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = {"net.minecraft.world.level.block.SculkVeinBlock$SculkVeinSpreaderConfig",
        "net.minecraft.world.level.block.MultifaceSpreader$DefaultSpreaderConfig"}, remap = false, priority = 900)
public abstract class MixinVeinQueries {
    @WrapOperation(method = {"stateCanBeReplaced", "canSpreadInto"}, require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/BlockGetter;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState c2me$veinRead(BlockGetter world, BlockPos pos, Operation<BlockState> original) {
        return SectionWindow.query(world, pos, original);
    }
}
