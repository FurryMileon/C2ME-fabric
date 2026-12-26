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

package com.ishland.c2me.opts.worldgen.general.mixin.columns;

import com.ishland.c2me.opts.worldgen.general.common.columns.ColumnGradient;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.densityfunction.ConstantDensityFunction;
import net.minecraft.world.gen.densityfunction.DensityFunction;
import net.minecraft.world.gen.densityfunction.GradientDensityFunction;
import net.minecraft.world.gen.densityfunction.RangeChoiceDensityFunction;
import net.minecraft.world.gen.densityfunction.SliceDensityFunction;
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
public abstract class MixinColumnRange {
    @Shadow @Final private Sampler input;
    @Shadow @Final private Sampler whenInRange;
    @Shadow @Final private Sampler whenOutOfRange;
    @Shadow @Final private float minInclusive;
    @Shadow @Final private float maxExclusive;

    @Inject(method = "fill", at = @At("HEAD"), cancellable = true)
    private void c2me$selectColumnRange(SamplingContext context, SampleBuffer output, SamplingRegion volume, CallbackInfo ci) {
        var predicate = input instanceof SliceDensityFunction.SamplerXz slice ? slice.input() : input;
        if (!(predicate instanceof GradientDensityFunction.ClampToEdgeSampler gradient) || gradient.axis() != Direction.Axis.Y) return;
        boolean constantInside = whenInRange instanceof ConstantDensityFunction.Sampler;
        if (!((constantInside ? whenInRange : whenOutOfRange) instanceof ConstantDensityFunction.Sampler constant)
                || !ColumnGradient.contiguous(volume, output)) return;

        int start = -1, end = 0, height = volume.sizeY();
        for (int y = 0; y < height; ++y) {
            float value = gradient.sample(volume.translateY(y));
            if (value >= minInclusive && value < maxExclusive) {
                if (start < 0) start = y;
                else if (end != y) return;
                end = y + 1;
            }
        }
        if (start == -1 || (start == 0 && end == height)) {
            (start == -1 ? whenOutOfRange : whenInRange).fill(context, output, volume);
        } else {
            // Never crop the variable sampler. Its cache key and interpolation grid span the whole input volume.
            Sampler variable = constantInside ? whenOutOfRange : whenInRange;
            if (!variable.getClass().getName().startsWith(DensityFunction.class.getPackageName() + ".")) return;
            variable.fill(context, output, volume);
            float fill = constant.value();
            for (int base = 0, size = volume.getVolume(); base < size; base += height) {
                if (constantInside) output.fill(base + start, end - start, fill);
                else {
                    output.fill(base, start, fill);
                    output.fill(base + end, height - end, fill);
                }
            }
        }
        ci.cancel();
    }
}
