/*
 * SPDX-License-Identifier: LGPL-3.0-only
 *
 * This file is a part of Concurrent Chunk Management Engine,
 * a mod designed to improve the chunk performance of Minecraft.
 *
 * Copyright (c) 2021-2026 ishland
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation, version 3 only.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.ishland.c2me.opts.worldgen.general.mixin.density;

import com.ishland.c2me.opts.worldgen.general.common.density.DensityKernels;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.densityfunction.RangeChoiceDensityFunction;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.SamplingContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RangeChoiceDensityFunction.VariableSampler.class, priority = 1000)
public abstract class MixinRangeChoiceSampler {
    @Shadow @Final private float minInclusive;
    @Shadow @Final private float maxExclusive;

    @Inject(method = "fill", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/gen/sampler/Sampler;fill(Lnet/minecraft/world/gen/sampler/SamplingContext;Lnet/minecraft/world/gen/sampler/SampleBuffer;Lnet/minecraft/util/math/noise/SamplingRegion;)V",
            ordinal = 2, shift = At.Shift.AFTER), require = 0, expect = 0)
    private void c2me$mergeAlternateDensity(SamplingContext context, SampleBuffer output, SamplingRegion volume, CallbackInfo ci,
                                             @Local(ordinal = 0) PooledSampleBuffer predicate,
                                             @Local(index = 5) boolean firstInRange,
                                             @Local(index = 6) LocalIntRef index,
                                             @Local(ordinal = 1) PooledSampleBuffer alternate) {
        int size = volume.getVolume();
        if (DensityKernels.mergeRange(output, predicate, alternate, size, index.get(), firstInRange,
                this.minInclusive, this.maxExclusive)) {
            // Finish the loop through vanilla's normal cleanup, including close ordering.
            index.set(size);
        }
    }
}
