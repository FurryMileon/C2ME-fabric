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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.density;

import net.minecraft.util.math.Direction;
import net.minecraft.world.gen.densityfunction.GradientDensityFunction;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.densityfunction.ConstantDensityFunction;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.Sampler;
import net.minecraft.world.gen.sampler.SamplingContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.world.gen.densityfunction.RangeChoiceDensityFunction$VariableSampler")
public abstract class MixinRangeChoiceSampler {
    @Shadow @Final private Sampler input;
    @Shadow @Final private Sampler whenInRange;
    @Shadow @Final private Sampler whenOutOfRange;
    @Shadow protected abstract boolean isInRange(float value);

    @Inject(method = "fill", at = @At("HEAD"), cancellable = true)
    private void fillRange(SamplingContext context, SampleBuffer output, SamplingRegion region, CallbackInfo ci) {
        boolean constantInside = whenInRange instanceof ConstantDensityFunction.Sampler;
        if (!((constantInside ? whenInRange : whenOutOfRange) instanceof ConstantDensityFunction.Sampler constant)) return;
        Sampler variable = constantInside ? whenOutOfRange : whenInRange;
        if (input instanceof GradientDensityFunction.ClampToEdgeSampler gradient && gradient.axis() == Direction.Axis.Y) {
            // Evaluate the actual gradient (including clamping/rounding), never assume Y == density.
            int lo = -1, hi = 0, height = region.sizeY();
            for (int y = 0; y < height; y++) {
                if (isInRange(input.sample(context, region.minBlockX(), region.translateY(y), region.minBlockZ()))) {
                    if (lo < 0) lo = y;
                    else if (hi != y) return;
                    hi = y + 1;
                }
            }
            if (lo < 0 || (lo == 0 && hi == height)) {
                (lo < 0 ? whenOutOfRange : whenInRange).fill(context, output, region);
            } else {
                // Keep the original volume for interpolation and cache keys.
                variable.fill(context, output, region);
                for (int offset = 0, end = region.getVolume(); offset < end; offset += height) {
                    if (constantInside) output.fill(offset + lo, hi - lo, constant.value());
                    else {
                        output.fill(offset, lo, constant.value());
                        output.fill(offset + hi, height - hi, constant.value());
                    }
                }
            }
        } else {
            try (var mask = context.allocateBufferFor(region)) {
                input.fill(context, mask, region);
                int first = 0, end = region.getVolume();
                while (first < end && isInRange(mask.get(first)) == constantInside) first++;
                if (first == end) {
                    output.fill(constant.value());
                } else {
                    variable.fill(context, output, region);
                    output.fill(0, first, constant.value());
                    for (int i = first + 1; i < end; i++) {
                        if (isInRange(mask.get(i)) == constantInside) output.set(i, constant.value());
                    }
                }
            }
        }
        ci.cancel();
    }
}
