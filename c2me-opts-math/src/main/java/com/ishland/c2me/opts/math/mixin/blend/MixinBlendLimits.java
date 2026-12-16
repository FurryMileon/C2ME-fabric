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

package com.ishland.c2me.opts.math.mixin.blend;

import com.ishland.c2me.opts.math.common.lattice.PerlinLattice;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.densityfunction.ClampDensityFunction;
import net.minecraft.world.gen.densityfunction.LerpDensityFunction;
import net.minecraft.world.gen.densityfunction.NoiseDensityFunction;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.Sampler;
import net.minecraft.world.gen.sampler.SamplingContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = LerpDensityFunction.SamplerVV.class, priority = 1000)
public abstract class MixinBlendLimits {
    @Shadow @Final private Sampler alpha;
    @Shadow @Final private Sampler first;
    @Shadow @Final private Sampler second;

    @Unique
    private static final String SAMPLE = "Lnet/minecraft/world/gen/sampler/Sampler;fill(Lnet/minecraft/world/gen/sampler/SamplingContext;Lnet/minecraft/world/gen/sampler/SampleBuffer;Lnet/minecraft/util/math/noise/SamplingRegion;)V";

    @WrapOperation(method = "fill", at = {
            @At(value = "INVOKE", target = SAMPLE, ordinal = 1),
            @At(value = "INVOKE", target = SAMPLE, ordinal = 2)
    }, require = 2)
    private void c2me$selectLimits(Sampler operand, SamplingContext context, SampleBuffer dst, SamplingRegion volume,
                                    Operation<Void> original, @Local(argsOnly = true) SampleBuffer weights) {
        if (first != second && (operand == first || operand == second)
                && alpha instanceof ClampDensityFunction.Sampler clamp && clamp.min() == 0 && clamp.max() == 1
                && first instanceof NoiseDensityFunction.UnshiftedSampler low && second instanceof NoiseDensityFunction.UnshiftedSampler high
                && PerlinLattice.canMask(context, weights, dst, volume, low, high)) {
            PerlinLattice scratch = PerlinLattice.scratch();
            if (scratch.beginLimit(weights, dst, volume, operand == first ? 1.0f : 0.0f)) {
                try {
                    original.call(operand, context, dst, volume);
                } finally {
                    scratch.endLimit();
                }
                return;
            }
        }
        original.call(operand, context, dst, volume);
    }
}
