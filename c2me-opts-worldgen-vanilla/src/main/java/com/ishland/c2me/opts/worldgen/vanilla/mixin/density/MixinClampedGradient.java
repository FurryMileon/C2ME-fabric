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
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.densityfunction.GradientDensityFunction;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.SamplingContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GradientDensityFunction.ClampToEdgeSampler.class)
public abstract class MixinClampedGradient {
    @Shadow public abstract Direction.Axis axis();
    @Shadow public abstract float sample(int coordinate);

    @Inject(method = "fill", at = @At("HEAD"), cancellable = true)
    private void copyColumns(SamplingContext context, SampleBuffer output, SamplingRegion region, CallbackInfo ci) {
        if (axis() != Direction.Axis.Y) return;
        // Y is the contiguous dimension. Evaluate the same gradient once per height,
        // then replicate the column in contiguous runs instead of writing with a stride.
        float[] values = output.getElems();
        int height = region.sizeY();
        for (int y = 0; y < height; y++) values[y] = sample(region.translateY(y));
        int size = region.getVolume();
        for (int copied = height; copied < size; ) {
            int count = Math.min(copied, size - copied);
            System.arraycopy(values, 0, values, copied, count);
            copied += count;
        }
        ci.cancel();
    }
}
