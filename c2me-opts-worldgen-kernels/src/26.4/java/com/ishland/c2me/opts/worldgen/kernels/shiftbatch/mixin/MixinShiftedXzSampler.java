// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.shiftbatch.mixin;

import com.ishland.c2me.opts.worldgen.kernels.shiftbatch.ShiftedNoiseBatch;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.generator.NoiseFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = NoiseFunction.ShiftedXzSampler.class, remap = false)
public abstract class MixinShiftedXzSampler {
    @ModifyExpressionValue(method = "sampleVolume", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/levelgen/densityfunction/DensityVolume;sizeX()I"), require = 1)
    private int c2me$shiftedStrips(int sizeX, @Local(ordinal = 1) int x, @Local(argsOnly = true) DensityBuffer output,
                                   @Local(argsOnly = true) SamplerContext context,
                                   @Local(argsOnly = true) DensityVolume volume, @Local ScopedDensityBuffer shiftZ) {
        if (x != 0) return sizeX;
        var sampler = (NoiseFunction.ShiftedXzSampler) (Object) this;
        // Only skip the point loop; vanilla still releases the shift buffer.
        return ShiftedNoiseBatch.trySample(context, sampler.noise(), output, null, shiftZ, volume,
                sampler.xzScale(), sampler.yScale()) ? 0 : sizeX;
    }
}
