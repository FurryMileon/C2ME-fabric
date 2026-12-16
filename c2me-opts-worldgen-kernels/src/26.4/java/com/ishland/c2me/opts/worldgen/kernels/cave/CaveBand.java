// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.cave;

import com.ishland.c2me.opts.worldgen.kernels.buffers.VolumeBuffers;
import net.minecraft.SharedConstants;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.densityfunction.CachingDensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.generator.NoiseFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.BinaryFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.SliceFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.UnaryFunction;

/** min(1, max(abs(choice) + k * width, cube(abs(plane + line) + width))). */
public final class CaveBand {
    private CaveBand() {}

    // The record's accessors are public, its declaring class is not.
    public interface Choice extends DensitySampler {
        DensitySampler input();
        float[] thresholds();
        DensitySampler[] samplers();
    }

    public static boolean sample(BinaryFunction.MaxSampler max, SamplerContext context, DensityBuffer out, DensityVolume v) {
        if (!(max.left() instanceof BinaryFunction.AddSampler a && a.left() instanceof UnaryFunction.AbsSampler abs
                && abs.input() instanceof Choice choice && a.right() instanceof BinaryFunction.ConstMulSampler scale
                && scale.left() instanceof CachingDensitySampler width && Float.isFinite(scale.right())
                && max.right() instanceof UnaryFunction.CubeSampler cube && cube.input() instanceof BinaryFunction.AddSampler b
                && b.right() == width && b.left() instanceof UnaryFunction.AbsSampler distance
                && distance.input() instanceof BinaryFunction.AddSampler axes
                && axes.left() instanceof SliceFunction.YSampler plane && axes.right() instanceof SliceFunction.XzSampler line
                && plane.input() instanceof CachingDensitySampler elevation && elevation.id() != width.id()
                && width.input() instanceof BinaryFunction.ConstAddSampler offset && noiseTerm(offset.left())
                && noiseTerm(elevation.input() instanceof SliceFunction.YSampler y ? y.input() : elevation.input())
                && line.input().getClass().getName().equals("net.minecraft.world.level.levelgen.densityfunction.generator.GradientFunction$ClampedSampler"))) {
            return false;
        }
        if (!supported(context, out, v) || !noiseTerm(choice.input()) || !noiseChoices(choice)) return false;

        // Width and elevation keep their original cache keys (including all three strides).
        // Only the uncached, pointwise noise subtree may see the smaller volume.
        DensityVolume xz = new DensityVolume(v.sizeX(), 1, v.sizeZ(), v.minBlockX(), plane.y(), v.minBlockZ(),
                v.stepBlockX(), v.stepBlockY(), v.stepBlockZ());
        DensityVolume y = new DensityVolume(1, v.sizeY(), 1, line.x(), v.minBlockY(), line.z(),
                v.stepBlockX(), v.stepBlockY(), v.stepBlockZ());
        try (var widths = context.acquireBuffer(v); var levels = context.acquireBuffer(xz); var heights = context.acquireBuffer(y)) {
            width.sampleVolume(context, widths, v);
            elevation.sampleVolume(context, levels, xz);
            line.input().sampleVolume(context, heights, y);
            fill(context, v, out.asArrayUnsafe(), choice, scale.right(), widths.asArrayUnsafe(),
                    levels.asArrayUnsafe(), heights.asArrayUnsafe());
        }
        return true;
    }

    private static boolean supported(SamplerContext context, DensityBuffer out, DensityVolume v) {
        return !SharedConstants.DEBUG_ENABLE_FARLANDS && v.sizeY() >= 8 && v.sizeX() > 0 && v.sizeZ() > 0
                && (long) v.sizeX() * v.sizeY() * v.sizeZ() == out.size() && VolumeBuffers.supported(context, out, v.size());
    }

    private static boolean noiseChoices(Choice choice) {
        if (choice.thresholds().length + 1 != choice.samplers().length) return false;
        for (DensitySampler branch : choice.samplers()) if (!noiseTerm(branch)) return false;
        return true;
    }

    private static boolean noiseTerm(DensitySampler sampler) {
        if (sampler instanceof BinaryFunction.ConstMulSampler mul) {
            if (!(Math.abs(mul.right()) <= 0x1p16f)) return false;
            sampler = mul.left();
        }
        // With wrapping enabled, the cell fractions are bounded. A finite stack and
        // these conservative scale limits leave room for all products and sums.
        return sampler instanceof NoiseFunction.Sampler n && Math.abs(n.xzScale()) <= 0x1p16
                && Math.abs(n.yScale()) <= 0x1p16 && n.noise() instanceof PerlinLayers.Stack stack
                && stack.c2me$plainLayers() != null;
    }

    private static DensityVolume slab(DensityVolume v, int first, int end) {
        return end - first == v.sizeY() ? v : new DensityVolume(v.sizeX(), end - first, v.sizeZ(),
                v.minBlockX(), v.blockY(first), v.minBlockZ(), v.stepBlockX(), v.stepBlockY(), v.stepBlockZ());
    }

    private static void fill(SamplerContext context, DensityVolume v, float[] result, Choice choice, float factor,
                             float[] widths, float[] levels, float[] heights) {
        int h = v.sizeY(), size = v.size();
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
                    result[base + y] = Mth.cube(r);
                    first = Math.min(first, y);
                    end = Math.max(end, y + 1);
                }
            }
        }
        if (end == 0) return;
        DensityVolume band = slab(v, first, end);
        try (var active = context.acquireBuffer(band)) {
            // sampleValue is not interchangeable: Perlin volume dots add X/Z before Y.
            choice.sampleVolume(context, active, band);
            float[] chosen = active.asArrayUnsafe();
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
