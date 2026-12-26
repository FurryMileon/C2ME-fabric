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
import net.minecraft.world.gen.densityfunction.GradientDensityFunction;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.SamplingContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GradientDensityFunction.ClampToEdgeSampler.class, priority = 1000)
public abstract class MixinClampedSampler {
    @Shadow public abstract Direction.Axis axis();
    @Shadow public abstract float sample(int coordinate);

    @Inject(method = "fill", at = @At("HEAD"), cancellable = true)
    private void c2me$fillColumns(SamplingContext context, SampleBuffer output, SamplingRegion volume, CallbackInfo ci) {
        if (axis() != Direction.Axis.Y || !ColumnGradient.contiguous(volume, output)) return;
        float[] data = output.getElems();
        int height = volume.sizeY();
        for (int y = 0; y < height; ++y) data[y] = sample(volume.translateY(y));
        // Y is contiguous. Copy only initialized values, including the final partial run.
        for (int copied = height, size = volume.getVolume(); copied < size;) {
            int run = Math.min(copied, size - copied);
            System.arraycopy(data, 0, data, copied, run);
            copied += run;
        }
        ci.cancel();
    }
}
