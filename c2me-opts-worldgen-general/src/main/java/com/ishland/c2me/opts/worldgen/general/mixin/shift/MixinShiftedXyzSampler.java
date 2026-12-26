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

package com.ishland.c2me.opts.worldgen.general.mixin.shift;

import com.ishland.c2me.opts.worldgen.general.common.shift.ShiftedNoiseBatch;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.densityfunction.NoiseDensityFunction;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.SamplingContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = NoiseDensityFunction.XyzShiftedSampler.class, priority = 1000)
public abstract class MixinShiftedXyzSampler {
    @ModifyExpressionValue(method = "fill", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/util/math/noise/SamplingRegion;sizeX()I"), require = 1)
    private int c2me$shiftedStrips(int sizeX, @Local(ordinal = 1) int x, @Local(argsOnly = true) SampleBuffer output,
                                   @Local(argsOnly = true) SamplingContext context,
                                   @Local(argsOnly = true) SamplingRegion volume, @Local(ordinal = 0) PooledSampleBuffer shiftY,
                                   @Local(ordinal = 1) PooledSampleBuffer shiftZ) {
        if (x != 0 || shiftY == null) return sizeX;
        var sampler = (NoiseDensityFunction.XyzShiftedSampler) (Object) this;
        // Only skip the point loop; vanilla still releases both shift buffers in order.
        return ShiftedNoiseBatch.trySample(context, sampler.noise(), output, shiftY, shiftZ, volume,
                sampler.xzScale(), sampler.yScale()) ? 0 : sizeX;
    }
}
