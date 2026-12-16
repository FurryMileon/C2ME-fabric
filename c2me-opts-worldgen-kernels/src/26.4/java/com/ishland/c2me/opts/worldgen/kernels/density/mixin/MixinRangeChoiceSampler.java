// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.density.mixin;

import com.ishland.c2me.opts.worldgen.kernels.density.DensityKernels;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.world.level.levelgen.densityfunction.op.RangeChoiceFunction$Sampler", remap = false)
public abstract class MixinRangeChoiceSampler {
    @Shadow @Final private float minInclusive;
    @Shadow @Final private float maxExclusive;

    @Inject(method = "sampleVolume", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/levelgen/densityfunction/DensitySampler;sampleVolume("
                    + "Lnet/minecraft/world/level/levelgen/densityfunction/SamplerContext;"
                    + "Lnet/minecraft/world/level/levelgen/densityfunction/DensityBuffer;"
                    + "Lnet/minecraft/world/level/levelgen/densityfunction/DensityVolume;)V",
            ordinal = 2, shift = At.Shift.AFTER), require = 1)
    private void c2me$mergeAlternateDensity(SamplerContext context, DensityBuffer output, DensityVolume volume, CallbackInfo ci,
                                             @Local(ordinal = 0) ScopedDensityBuffer predicate,
                                             @Local(index = 5) boolean firstInRange,
                                             @Local(index = 6) LocalIntRef index,
                                             @Local(ordinal = 1) ScopedDensityBuffer alternate) {
        int size = volume.size();
        if (DensityKernels.mergeRange(output, predicate, alternate, size, index.get(), firstInRange,
                this.minInclusive, this.maxExclusive)) {
            // Finish the loop through vanilla's normal cleanup, including close ordering.
            index.set(size);
        }
    }
}
