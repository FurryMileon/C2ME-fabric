// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.ridges.mixin;

import com.ishland.c2me.opts.worldgen.kernels.ridges.RidgeProgram;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.generator.ConstantFunction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.world.level.levelgen.densityfunction.op.RangeChoiceFunction$Sampler", remap = false)
public abstract class MixinRangeChoice {
    @Shadow @Final private DensitySampler input;
    @Shadow @Final private DensitySampler whenInRange;
    @Shadow @Final private DensitySampler whenOutOfRange;
    @Shadow @Final private float minInclusive;
    @Shadow @Final private float maxExclusive;

    @Inject(method = "sampleVolume", at = @At("HEAD"), cancellable = true)
    private void c2me$pullRidges(SamplerContext context, DensityBuffer output, DensityVolume volume, CallbackInfo ci) {
        if (whenInRange instanceof ConstantFunction.Sampler constant && RidgeProgram.run(context, output, volume,
                input, minInclusive, maxExclusive, constant.value(), whenOutOfRange)) ci.cancel();
    }
}
