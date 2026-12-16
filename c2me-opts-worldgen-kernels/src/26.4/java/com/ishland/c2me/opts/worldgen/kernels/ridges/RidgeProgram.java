// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.ridges;

import com.ishland.c2me.opts.worldgen.kernels.buffers.VolumeBuffers;
import net.minecraft.world.level.levelgen.densityfunction.CachingDensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.op.BinaryFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.UnaryFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.upscale.UpscaleFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.upscale.Upscaler;

import static net.minecraft.world.level.levelgen.densityfunction.op.upscale.UpscaleFunction.Mode.INTERPOLATE_LINEAR;

/** Keep the actual coarse samples, not a block-sized volume per edge of the graph. */
public final class RidgeProgram {
    private RidgeProgram() {}

    public interface Grid {
        DensitySampler input();
        UpscaleFunction.Axis x();
        UpscaleFunction.Axis y();
        UpscaleFunction.Axis z();
        Upscaler.Cache upscalerCache();

        default boolean c2me$linearCells() {
            return x().mode() == INTERPOLATE_LINEAR && x().cellSize() == 4
                    && y().mode() == INTERPOLATE_LINEAR && y().cellSize() == 8
                    && z().mode() == INTERPOLATE_LINEAR && z().cellSize() == 4;
        }
    }

    public static boolean run(SamplerContext context, DensityBuffer output, DensityVolume v,
                              DensitySampler predicate, float lo, float hi, float flat, DensitySampler branch) {
        // Only these aligned game samplers accept the destination in place of
        // their temporary predicate. Their own children still get scoped buffers.
        DensitySampler source = predicate instanceof CachingDensitySampler cache ? cache.input() : predicate;
        if (!(source instanceof Grid selector) || !selector.c2me$linearCells()) return false;
        Grid bias;
        float factor;
        BinaryFunction.MaxSampler max;
        if (branch instanceof BinaryFunction.ConstSubSampler sub && sub.right() instanceof BinaryFunction.MaxSampler m) {
            bias = null;
            factor = sub.left();
            max = m;
        } else if (branch instanceof BinaryFunction.AddSampler sum && sum.left() instanceof Grid width
                && sum.right() instanceof BinaryFunction.ConstMulSampler scaled
                && scaled.left() instanceof BinaryFunction.MaxSampler m && width.c2me$linearCells()) {
            bias = width;
            factor = scaled.right();
            max = m;
        } else return false;
        if (!(max.left() instanceof UnaryFunction.AbsSampler absA && absA.input() instanceof Grid a
                && max.right() instanceof UnaryFunction.AbsSampler absB && absB.input() instanceof Grid b
                && a.c2me$linearCells() && b.c2me$linearCells()) || !supported(context, output, v)) return false;

        // The predicate has exactly one consumer. Overwrite each lane only after reading it.
        predicate.sampleVolume(context, output, v);
        float[] dst = output.asArrayUnsafe();
        int i = 0;
        while (i < output.size() && dst[i] >= lo && dst[i] < hi) ++i;
        if (i == output.size()) {
            output.fill(flat);
            return true;
        }
        DensityVolume grid = new DensityVolume(v.sizeX() / 4 + 1, v.sizeY() / 8 + 1, v.sizeZ() / 4 + 1,
                v.minBlockX(), v.minBlockY(), v.minBlockZ(), 4, 8, 4);
        // Never sample a leaf twice, even on the cold fallback. The grid, origin, stride and
        // encounter order are precisely those of the aligned INTERPOLATE_LINEAR axis plans.
        try (var widths = bias == null ? null : context.acquireBuffer(grid);
             var left = context.acquireBuffer(grid); var right = context.acquireBuffer(grid)) {
            if (bias != null) bias.input().sampleVolume(context, widths, grid);
            a.input().sampleVolume(context, left, grid);
            b.input().sampleVolume(context, right, grid);
            if (!bounded(left) || !bounded(right) || (widths != null && !bounded(widths))) {
                dense(context, grid, v, dst, a, left, b, right, bias, widths, lo, hi, flat, factor);
            } else {
                pull(v, grid, dst, left.asArrayUnsafe(), right.asArrayUnsafe(),
                        widths == null ? null : widths.asArrayUnsafe(), lo, hi, flat, factor);
            }
        }
        return true;
    }

    private static boolean supported(SamplerContext context, DensityBuffer out, DensityVolume v) {
        if (v.stepBlockX() != 1 || v.stepBlockZ() != 1 || v.stepBlockY() != 1
                || ((v.minBlockX() | v.minBlockZ() | v.sizeX() | v.sizeZ()) & 3) != 0
                || ((v.minBlockY() | v.sizeY()) & 7) != 0 || v.sizeX() < 4 || v.sizeY() < 8 || v.sizeZ() < 4
                || v.sizeX() > 256 || v.sizeZ() > 256 || v.sizeY() > 4096) return false;
        return VolumeBuffers.supported(context, out, v.size());
    }

    private static boolean bounded(DensityBuffer src) {
        float[] array = src.asArrayUnsafe();
        for (int i = 0; i < src.size(); ++i) if (!(Math.abs(array[i]) <= 0x1p120F)) return false;
        return true;
    }

    private static void pull(DensityVolume v, DensityVolume grid, float[] dst, float[] a, float[] b, float[] w,
                             float lo, float hi, float flat, float factor) {
        int dx = grid.strideX(), dz = grid.strideZ(), pos = 0;
        for (int x = 0; x < v.sizeX(); ++x) {
            float fx = (x & 3) * 0.25f;
            for (int z = 0; z < v.sizeZ(); ++z) {
                float fz = (z & 3) * 0.25f;
                int src = (x >> 2) * dx + (z >> 2) * dz;
                boolean haveLower = false;
                float a1 = 0, b1 = 0, w1 = 0;
                for (int end = pos + v.sizeY(); pos < end; ++src, pos += 8) {
                    // A whole rejected cell needs neither its faces nor any of the per-lane arithmetic.
                    int first = pos;
                    while (first < pos + 8 && dst[first] >= lo && dst[first] < hi) dst[first++] = flat;
                    if (first == pos + 8) {
                        haveLower = false;
                        continue;
                    }
                    float a0 = haveLower ? a1 : xz(a, src, dx, dz, fx, fz);
                    float b0 = haveLower ? b1 : xz(b, src, dx, dz, fx, fz);
                    float w0 = w == null ? 0 : haveLower ? w1 : xz(w, src, dx, dz, fx, fz);
                    a1 = xz(a, src + 1, dx, dz, fx, fz);
                    b1 = xz(b, src + 1, dx, dz, fx, fz);
                    if (w != null) w1 = xz(w, src + 1, dx, dz, fx, fz);
                    haveLower = true;
                    float da = (a1 - a0) * 0.125f, db = (b1 - b0) * 0.125f, dw = (w1 - w0) * 0.125f;
                    for (int j = first; j < pos + 8; ++j) {
                        float p = dst[j];
                        if (p >= lo && p < hi) dst[j] = flat;
                        else {
                            float fy = j - pos;
                            float peak = Math.max(Math.abs(a0 + da * fy), Math.abs(b0 + db * fy));
                            dst[j] = w == null ? factor - peak : (w0 + dw * fy) + peak * factor;
                        }
                    }
                }
            }
        }
    }

    private static float xz(float[] values, int i, int dx, int dz, float x, float z) {
        float left = (1.0f - x) * values[i] + x * values[i + dx];
        float right = (1.0f - x) * values[i + dz] + x * values[i + dz + dx];
        return (1.0f - z) * left + z * right;
    }

    private static Upscaler.AxisPlan plan(int size, int origin, int step) {
        return new Upscaler.AxisPlan(INTERPOLATE_LINEAR, false, size, origin, step, size - 1, 0, step);
    }

    // Preserve the game's behavior for non-finite or overflowing inputs, including the
    // volume max operation which keeps its left operand on an unordered comparison.
    private static void dense(SamplerContext ctx, DensityVolume grid, DensityVolume v, float[] dst,
                              Grid a, DensityBuffer av, Grid b, DensityBuffer bv, Grid w, DensityBuffer wv,
                              float lo, float hi, float flat, float factor) {
        var x = plan(grid.sizeX(), grid.minBlockX(), 4);
        var y = plan(grid.sizeY(), grid.minBlockY(), 8);
        var z = plan(grid.sizeZ(), grid.minBlockZ(), 4);
        try (var left = ctx.acquireBuffer(v); var right = ctx.acquireBuffer(v);
             var width = w == null ? null : ctx.acquireBuffer(v)) {
            if (w != null) Upscaler.upscale(w.upscalerCache(), x, y, z, width, v, wv, grid);
            Upscaler.upscale(a.upscalerCache(), x, y, z, left, v, av, grid);
            Upscaler.upscale(b.upscalerCache(), x, y, z, right, v, bv, grid);
            for (int i = 0; i < v.size(); ++i) {
                float peak = Math.abs(left.get(i)), other = Math.abs(right.get(i));
                if (other > peak) peak = other;
                dst[i] = dst[i] >= lo && dst[i] < hi ? flat
                        : w == null ? factor - peak : width.get(i) + peak * factor;
            }
        }
    }
}
