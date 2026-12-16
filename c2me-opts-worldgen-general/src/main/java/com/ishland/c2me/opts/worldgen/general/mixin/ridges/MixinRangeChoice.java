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

package com.ishland.c2me.opts.worldgen.general.mixin.ridges;

import com.ishland.c2me.opts.worldgen.general.common.ridges.RidgeProgram;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.densityfunction.ConstantDensityFunction;
import net.minecraft.world.gen.densityfunction.RangeChoiceDensityFunction;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.Sampler;
import net.minecraft.world.gen.sampler.SamplingContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RangeChoiceDensityFunction.VariableSampler.class, priority = 1000)
public abstract class MixinRangeChoice {
    @Shadow @Final private Sampler input;
    @Shadow @Final private Sampler whenInRange;
    @Shadow @Final private Sampler whenOutOfRange;
    @Shadow @Final private float minInclusive;
    @Shadow @Final private float maxExclusive;

    @Inject(method = "fill", at = @At("HEAD"), cancellable = true)
    private void c2me$pullRidges(SamplingContext context, SampleBuffer output, SamplingRegion volume, CallbackInfo ci) {
        if (whenInRange instanceof ConstantDensityFunction.Sampler constant && RidgeProgram.run(context, output, volume,
                input, minInclusive, maxExclusive, constant.value(), whenOutOfRange)) ci.cancel();
    }
}
