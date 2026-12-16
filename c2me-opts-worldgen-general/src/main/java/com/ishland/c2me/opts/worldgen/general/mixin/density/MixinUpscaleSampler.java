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

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.ishland.c2me.opts.worldgen.general.common.density.DensityKernels;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.Upscaler;
import net.minecraft.world.gen.densityfunction.UpscaleDensityFunction;
import net.minecraft.world.gen.sampler.SampleBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = UpscaleDensityFunction.GeneralSampler.class, priority = 1000)
public abstract class MixinUpscaleSampler {
    @WrapOperation(method = "upscale", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/gen/Upscaler;upscale(Lnet/minecraft/world/gen/Upscaler$Cache;Lnet/minecraft/world/gen/Upscaler$AxisPlan;Lnet/minecraft/world/gen/Upscaler$AxisPlan;Lnet/minecraft/world/gen/Upscaler$AxisPlan;Lnet/minecraft/world/gen/sampler/SampleBuffer;Lnet/minecraft/util/math/noise/SamplingRegion;Lnet/minecraft/world/gen/sampler/SampleBuffer;Lnet/minecraft/util/math/noise/SamplingRegion;)V"), require = 1)
    private void c2me$upscaleDensityColumns(Upscaler.Cache cache, Upscaler.AxisPlan x, Upscaler.AxisPlan y, Upscaler.AxisPlan z,
                                            SampleBuffer output, SamplingRegion outputVolume,
                                            SampleBuffer input, SamplingRegion inputVolume, Operation<Void> original) {
        if (!DensityKernels.upscaleLinearY(x, y, z, output, outputVolume, input, inputVolume)) {
            original.call(cache, x, y, z, output, outputVolume, input, inputVolume);
        }
    }
}
