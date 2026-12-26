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

package com.ishland.c2me.opts.worldgen.general.common.cave;

import com.ishland.c2me.base.common.density.VolumeBuffers;
import net.minecraft.SharedConstants;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.densityfunction.BinaryOperationDensityFunction;
import net.minecraft.world.gen.densityfunction.GradientDensityFunction;
import net.minecraft.world.gen.densityfunction.IntervalSelectDensityFunction;
import net.minecraft.world.gen.densityfunction.NoiseDensityFunction;
import net.minecraft.world.gen.densityfunction.SliceDensityFunction;
import net.minecraft.world.gen.densityfunction.UnaryOperationDensityFunction;
import net.minecraft.world.gen.sampler.CachingSampler;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.Sampler;
import net.minecraft.world.gen.sampler.SamplingContext;

/** min(1, max(abs(choice) + k * width, cube(abs(plane + line) + width))). */
public final class CaveBand {
    private CaveBand() {}

    public static boolean sample(BinaryOperationDensityFunction.Max max, SamplingContext context, SampleBuffer out, SamplingRegion v) {
        if (!(max.left() instanceof BinaryOperationDensityFunction.AddSampler a && a.left() instanceof UnaryOperationDensityFunction.AbsSampler abs
                && abs.input() instanceof IntervalSelectDensityFunction.MultiThresholdSampler choice && a.right() instanceof BinaryOperationDensityFunction.ScaleSampler scale
                && scale.left() instanceof CachingSampler width && Float.isFinite(scale.right())
                && max.right() instanceof UnaryOperationDensityFunction.CubeSampler cube && cube.input() instanceof BinaryOperationDensityFunction.AddSampler b
                && b.right() == width && b.left() instanceof UnaryOperationDensityFunction.AbsSampler distance
                && distance.input() instanceof BinaryOperationDensityFunction.AddSampler axes
                && axes.left() instanceof SliceDensityFunction.SamplerY plane && axes.right() instanceof SliceDensityFunction.SamplerXz line
                && plane.input() instanceof CachingSampler elevation && elevation.id() != width.id()
                && width.input() instanceof BinaryOperationDensityFunction.OffsetSampler offset && noiseTerm(offset.left())
                && noiseTerm(elevation.input() instanceof SliceDensityFunction.SamplerY y ? y.input() : elevation.input())
                && line.input().getClass().equals(GradientDensityFunction.ClampToEdgeSampler.class))) {
            return false;
        }
        if (!supported(context, out, v) || !noiseTerm(choice.input()) || !noiseChoices(choice)) return false;

        // Width and elevation keep their original cache keys (including all three strides).
        // Only the uncached, pointwise noise subtree may see the smaller volume.
        SamplingRegion xz = new SamplingRegion(v.sizeX(), 1, v.sizeZ(), v.minBlockX(), plane.y(), v.minBlockZ(),
                v.stepBlockX(), v.stepBlockY(), v.stepBlockZ());
        SamplingRegion y = new SamplingRegion(1, v.sizeY(), 1, line.x(), v.minBlockY(), line.z(),
                v.stepBlockX(), v.stepBlockY(), v.stepBlockZ());
        try (var widths = context.allocateBufferFor(v); var levels = context.allocateBufferFor(xz); var heights = context.allocateBufferFor(y)) {
            width.fill(context, widths, v);
            elevation.fill(context, levels, xz);
            line.input().fill(context, heights, y);
            fill(context, v, out.getElems(), choice, scale.right(), widths.getElems(),
                    levels.getElems(), heights.getElems());
        }
        return true;
    }

    private static boolean supported(SamplingContext context, SampleBuffer out, SamplingRegion v) {
        return !SharedConstants.DEBUG_ENABLE_FARLANDS && v.sizeY() >= 8 && v.sizeX() > 0 && v.sizeZ() > 0
                && (long) v.sizeX() * v.sizeY() * v.sizeZ() == out.count() && VolumeBuffers.supported(context, out, v.getVolume());
    }

    private static boolean noiseChoices(IntervalSelectDensityFunction.MultiThresholdSampler choice) {
        if (choice.thresholds().length + 1 != choice.samplers().length) return false;
        for (Sampler branch : choice.samplers()) if (!noiseTerm(branch)) return false;
        return true;
    }

    private static boolean noiseTerm(Sampler sampler) {
        if (sampler instanceof BinaryOperationDensityFunction.ScaleSampler mul) {
            if (!(Math.abs(mul.right()) <= 0x1p16f)) return false;
            sampler = mul.left();
        }
        // With wrapping enabled, the cell fractions are bounded. A finite stack and
        // these conservative scale limits leave room for all products and sums.
        return sampler instanceof NoiseDensityFunction.UnshiftedSampler n && Math.abs(n.xzScale()) <= 0x1p16
                && Math.abs(n.yScale()) <= 0x1p16 && n.noise() instanceof PerlinLayers.Stack stack
                && stack.c2me$plainLayers() != null;
    }

    private static SamplingRegion slab(SamplingRegion v, int first, int end) {
        return end - first == v.sizeY() ? v : new SamplingRegion(v.sizeX(), end - first, v.sizeZ(),
                v.minBlockX(), v.translateY(first), v.minBlockZ(), v.stepBlockX(), v.stepBlockY(), v.stepBlockZ());
    }

    private static void fill(SamplingContext context, SamplingRegion v, float[] result, IntervalSelectDensityFunction.MultiThresholdSampler choice, float factor,
                             float[] widths, float[] levels, float[] heights) {
        int h = v.sizeY(), size = v.getVolume();
        int first = h, end = 0;
        for (int base = 0, col = 0; base < size; base += h, ++col) {
            float elevation = levels[col];
            for (int y = 0; y < h; ++y) {
                float width = widths[base + y];
                float r = Math.abs(elevation + heights[y]) + width;
                // For r >= 1 the rounded cube is also >= 1. The other side must
                // not be NaN: vanilla max keeps its left operand on unordered input.
                if (r >= 1.0f && Float.isFinite(width)) {
                    result[base + y] = 1.0f;
                } else {
                    result[base + y] = MathHelper.cube(r);
                    first = Math.min(first, y);
                    end = Math.max(end, y + 1);
                }
            }
        }
        if (end == 0) return;
        SamplingRegion band = slab(v, first, end);
        try (var active = context.allocateBufferFor(band)) {
            // sampleValue is not interchangeable: Perlin volume dots add X/Z before Y.
            choice.fill(context, active, band);
            float[] chosen = active.getElems();
            for (int base = 0, j = 0; base < size; base += h) {
                for (int i = base + first; i < base + end; ++i) {
                    float left = Math.abs(chosen[j++]) + widths[i] * factor;
                    float right = result[i];
                    float peak = right > left ? right : left;
                    result[i] = 1.0f < peak ? 1.0f : peak;
                }
            }
        }
    }
}
