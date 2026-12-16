// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.spread.mixin;

import com.ishland.c2me.opts.worldgen.kernels.spread.VeinOcclusion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.MultifaceSpreader;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = MultifaceSpreader.class, remap = false)
public abstract class MixinWorldgenSpread {
    @Shadow @Final private MultifaceSpreader.SpreadConfig config;
    @Unique private static final Direction[] c2me$spreadOrder = Direction.stream().toArray(Direction[]::new);

    @Inject(method = "spreadAll", at = @At("HEAD"), cancellable = true)
    private void c2me$iterateFaces(BlockState state, LevelAccessor level, BlockPos pos, boolean postProcess,
                                   CallbackInfoReturnable<Long> cir) {
        if (level.getClass() != WorldGenRegion.class || ((Object) this).getClass() != MultifaceSpreader.class) return;
        var spreader = (MultifaceSpreader) (Object) this;
        long placed = 0;
        WorldGenRegion region = (WorldGenRegion) level;
        if (state.getClass() == BlockState.class && VeinOcclusion.supported(spreader, region, pos)) {
            cir.setReturnValue(VeinOcclusion.spread(spreader, region, pos, state, postProcess));
            return;
        }
        for (Direction face : c2me$spreadOrder) {
            if (!config.canSpreadFrom(state, face)) continue;
            for (Direction toward : c2me$spreadOrder) {
                if (spreader.spreadFromFaceTowardDirection(state, level, pos, face, toward, postProcess).isPresent()) ++placed;
            }
        }
        cir.setReturnValue(placed);
    }
}
