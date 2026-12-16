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

package com.ishland.c2me.opts.worldgen.general.common.planes;

import com.ishland.c2me.base.common.density.VolumeBuffers;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.densityfunction.BinaryOperationDensityFunction;
import net.minecraft.world.gen.densityfunction.GradientDensityFunction;
import net.minecraft.world.gen.densityfunction.LerpDensityFunction;
import net.minecraft.world.gen.densityfunction.SliceDensityFunction;
import net.minecraft.world.gen.densityfunction.UnaryOperationDensityFunction;
import net.minecraft.world.gen.sampler.CachingSampler;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.Sampler;
import net.minecraft.world.gen.sampler.SamplingContext;

public final class TerrainPlanes {
    private TerrainPlanes() {
    }

    public static boolean fill(UnaryOperationDensityFunction.ScaleNegativeSampler activation, SamplingContext context,
                               SampleBuffer output, SamplingRegion volume) {
        // The scaled terrain arm of sloped_cheese: quarter_negative(((Y + offset) + jagged) * factor) * 4.
        if (activation.negativeFactor() != 0.25F
                || !(activation.input() instanceof BinaryOperationDensityFunction.MultiplySampler scale)
                || !(scale.left() instanceof BinaryOperationDensityFunction.AddSampler terrain)
                || !(terrain.left() instanceof BinaryOperationDensityFunction.AddSampler depth)
                || !(depth.left() instanceof SliceDensityFunction.SamplerXz strip)
                || !(depth.right() instanceof SliceDensityFunction.SamplerY offset)
                || !(terrain.right() instanceof SliceDensityFunction.SamplerY jagged)
                || !(scale.right() instanceof SliceDensityFunction.SamplerY factor)
                || offset.y() != jagged.y() || offset.y() != factor.y()) return false;

        int height = volume.sizeY();
        if (height == 1 || volume.getVolume() == height || !VolumeBuffers.supported(context, output, volume.getVolume())) return false;
        Sampler gradient = strip.input();
        if (!gradient.getClass().equals(GradientDensityFunction.ClampToEdgeSampler.class)
                || !(cachedPlaneInput(offset) instanceof LerpDensityFunction.SamplerVV)
                || !(cachedPlaneInput(jagged) instanceof BinaryOperationDensityFunction.MultiplySampler)
                || !(cachedPlaneInput(factor) instanceof LerpDensityFunction.SamplerCV blend)
                || blend.first() != 10.0F) return false;

        // These are the exact volumes of the slice children, including steps on the fixed axes.
        SamplingRegion column = new SamplingRegion(1, height, 1, strip.x(), volume.minBlockY(), strip.z(),
                volume.stepBlockX(), volume.stepBlockY(), volume.stepBlockZ());
        SamplingRegion plane = new SamplingRegion(volume.sizeX(), 1, volume.sizeZ(),
                volume.minBlockX(), offset.y(), volume.minBlockZ(),
                volume.stepBlockX(), volume.stepBlockY(), volume.stepBlockZ());
        gradient.fill(context, output.limit(height), column);
        // Keep independent copies: later children may replace a previously sampled cache entry.
        try (PooledSampleBuffer offsets = context.allocateBufferFor(plane)) {
            offset.input().fill(context, offsets, plane);
            try (PooledSampleBuffer jaggedness = context.allocateBufferFor(plane)) {
                jagged.input().fill(context, jaggedness, plane);
                try (PooledSampleBuffer factors = context.allocateBufferFor(plane)) {
                    factor.input().fill(context, factors, plane);
                    combine(output.getElems(), offsets.getElems(), jaggedness.getElems(),
                            factors.getElems(), plane.getVolume(), height);
                }
            }
        }
        return true;
    }

    private static Sampler cachedPlaneInput(SliceDensityFunction.SamplerY slice) {
        // Inspect the prepared cache, but still sample through it with its original plane key.
        if (slice.input() instanceof CachingSampler cache
                && cache.input() instanceof SliceDensityFunction.SamplerY cachedSlice && cachedSlice.y() == slice.y()) {
            return cachedSlice.input();
        }
        return null;
    }

    private static void combine(float[] output, float[] offsets, float[] jaggedness, float[] factors,
                                int columns, int height) {
        // The first column holds the Y strip. Write it last so other columns can reuse it in place.
        for (int column = columns - 1; column >= 0; --column) {
            float offset = offsets[column];
            float jagged = jaggedness[column];
            float factor = factors[column];
            int base = column * height;
            for (int y = 0; y < height; ++y) {
                float density = ((output[y] + offset) + jagged) * factor;
                output[base + y] = (density > 0.0F ? density : density * 0.25F) * 4.0F;
            }
        }
    }
}
