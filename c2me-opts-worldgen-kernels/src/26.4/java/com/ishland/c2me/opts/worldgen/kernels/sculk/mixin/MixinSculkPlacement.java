// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.sculk.mixin;

import com.ishland.c2me.opts.worldgen.kernels.readzone.RegionView;
import com.ishland.c2me.opts.worldgen.kernels.sculk.WorldgenHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.world.level.block.SculkVeinBlock$SculkVeinSpreaderConfig", remap = false)
public abstract class MixinSculkPlacement {
    @Inject(method = "stateCanBeReplaced", at = @At("HEAD"), cancellable = true, require = 0)
    private void c2me$solidTarget(BlockGetter view, BlockPos source, BlockPos pos, Direction face, BlockState target,
                                   CallbackInfoReturnable<Boolean> cir) {
        if (!WorldgenHooks.PLAIN_READS || (target != Blocks.SCULK.defaultBlockState()
                && target != Blocks.STONE.defaultBlockState() && target != Blocks.DEEPSLATE.defaultBlockState())) return;
        if (view == null || view.getClass() != WorldGenRegion.class || source == null || source.getClass() != BlockPos.class
                || pos.getClass() != BlockPos.class || face == null || source.distManhattan(pos) > 1) return;
        // Wrap-around can query a dynamic corner shape. The other spreads read a support
        // that is guaranteed available if it lies in the same, just-read, writable chunk.
        int x = (pos.getX() & 15) + face.getStepX();
        int z = (pos.getZ() & 15) + face.getStepZ();
        if ((x | z) >>> 4 == 0 && ((WorldGenRegion) view).isWithinWriteZone(pos)
                && ((RegionView) view).c2me$plainProtoChunk(pos.getX() >> 4, pos.getZ() >> 4)
                && !target.canBeReplaced() && !target.isAir()) cir.setReturnValue(false);
    }
}
