// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.climate.mixin;

import com.ishland.c2me.opts.worldgen.kernels.climate.DepthGroupedClimateTree;
import com.ishland.c2me.opts.worldgen.kernels.climate.PackedClimateTree;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = PackedClimateTree.class, remap = false)
public abstract class MixinPackedClimateTreeDepth {
    @Shadow @Final private Object[] leaves;
    @Unique private DepthGroupedClimateTree c2me$depthGroups;

    @Inject(method = "<init>", at = @At("RETURN"), require = 1)
    private void c2me$groupDepths(CallbackInfo ci) {
        this.c2me$depthGroups = DepthGroupedClimateTree.create(this.leaves);
    }

    @Inject(method = "search", at = @At("HEAD"), cancellable = true, require = 1)
    private void c2me$searchByDepth(Climate.TargetPoint target, Object previous, CallbackInfoReturnable<Object> cir) {
        // The v6 RTree adapter still owns metric checks, retirement, and lastResult.
        DepthGroupedClimateTree groups = this.c2me$depthGroups;
        if (groups != null) {
            cir.setReturnValue(groups.search(target, previous));
        }
    }
}
