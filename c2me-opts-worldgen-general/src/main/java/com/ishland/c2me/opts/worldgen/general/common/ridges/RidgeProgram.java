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

package com.ishland.c2me.opts.worldgen.general.common.ridges;

import com.ishland.c2me.base.common.density.VolumeBuffers;
import com.ishland.c2me.base.common.theinterface.INativeSampleBuffer;
import com.ishland.c2me.base.common.theinterface.ITerrainMinimum;
import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.common.density.DensityKernels;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.Upscaler;
import net.minecraft.world.gen.densityfunction.BinaryOperationDensityFunction;
import net.minecraft.world.gen.densityfunction.ConstantDensityFunction;
import net.minecraft.world.gen.densityfunction.RangeChoiceDensityFunction;
import net.minecraft.world.gen.densityfunction.UnaryOperationDensityFunction;
import net.minecraft.world.gen.densityfunction.UpscaleDensityFunction;
import net.minecraft.world.gen.sampler.CachingSampler;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.SampleBufferPool;
import net.minecraft.world.gen.sampler.Sampler;
import net.minecraft.world.gen.sampler.SamplingContext;

import static net.minecraft.world.gen.densityfunction.UpscaleDensityFunction.Mode.INTERPOLATE_LINEAR;

/** Keep the actual coarse samples, not a block-sized volume per edge of the graph. */
public final class RidgeProgram {
    private RidgeProgram() {}

    public static boolean linearCells(UpscaleDensityFunction.GeneralSampler grid) {
        return DensityKernels.PLAIN_INTERPOLATION
                && grid.x().mode() == INTERPOLATE_LINEAR && grid.x().cellSize() == 4
                && grid.y().mode() == INTERPOLATE_LINEAR && grid.y().cellSize() == 8
                && grid.z().mode() == INTERPOLATE_LINEAR && grid.z().cellSize() == 4;
    }

    public static boolean run(SamplingContext context, SampleBuffer output, SamplingRegion v,
                              Sampler predicate, float lo, float hi, float flat, Sampler branch) {
        return run(context, output, v, predicate, lo, hi, flat, branch, null, null, false);
    }

    private static final class Vanilla {
        static final boolean RIDGES = DensityKernels.PLAIN_INTERPOLATION && WorldgenMixins.unmodified(
                RangeChoiceDensityFunction.VariableSampler.class, ConstantDensityFunction.Sampler.class,
                BinaryOperationDensityFunction.AddSampler.class, BinaryOperationDensityFunction.ScaleSampler.class,
                BinaryOperationDensityFunction.InvertSampler.class, BinaryOperationDensityFunction.Max.class,
                UnaryOperationDensityFunction.AbsSampler.class, SamplingRegion.class, SampleBuffer.class,
                PooledSampleBuffer.class, SampleBufferPool.class)
                && WorldgenMixins.unmodified(SamplingContext.class, "allocateBufferFor")
                && WorldgenMixins.unmodified(MathHelper.class, "floorDiv", "isMultipleOf");
        static final boolean MINIMUM = RIDGES && WorldgenMixins.unmodified(
                BinaryOperationDensityFunction.Min.class, UnaryOperationDensityFunction.SqueezeSampler.class)
                && WorldgenMixins.unmodified(MathHelper.class, "cube");
    }

    public static boolean minimum(BinaryOperationDensityFunction.Min min, SamplingContext context, SampleBuffer output,
                                  SamplingRegion v, boolean addZero, ITerrainMinimum.Kernel kernel) {
        if (v.sizeX() != 16 || v.sizeY() != 384 || v.sizeZ() != 16
                || !(min.left() instanceof UnaryOperationDensityFunction.SqueezeSampler squeeze)
                || !(squeeze.input() instanceof UpscaleDensityFunction.GeneralSampler terrain) || !linearCells(terrain)
                || !(min.right() instanceof RangeChoiceDensityFunction.VariableSampler choice) || !Vanilla.MINIMUM
                || !(choice.whenInRange() instanceof ConstantDensityFunction.Sampler constant)
                || !(choice.input() instanceof UpscaleDensityFunction.GeneralSampler)
                || !(choice.whenOutOfRange() instanceof BinaryOperationDensityFunction.AddSampler)) return false;
        return run(context, output, v, choice.input(), choice.minInclusive(), choice.maxExclusive(), constant.value(),
                choice.whenOutOfRange(), terrain, kernel, addZero);
    }

    private static boolean run(SamplingContext context, SampleBuffer output, SamplingRegion v, Sampler predicate,
                               float lo, float hi, float flat, Sampler branch, UpscaleDensityFunction.GeneralSampler terrain,
                               ITerrainMinimum.Kernel kernel, boolean addZero) {
        if (!Vanilla.RIDGES) return false;
        // Only these aligned game samplers accept the destination in place of
        // their temporary predicate. Their own children still get scoped buffers.
        Sampler source = predicate instanceof CachingSampler cache ? cache.input() : predicate;
        if (!(source instanceof UpscaleDensityFunction.GeneralSampler selector) || !linearCells(selector)) return false;
        UpscaleDensityFunction.GeneralSampler bias;
        float factor;
        BinaryOperationDensityFunction.Max max;
        if (branch instanceof BinaryOperationDensityFunction.InvertSampler sub && sub.right() instanceof BinaryOperationDensityFunction.Max m) {
            bias = null;
            factor = sub.left();
            max = m;
        } else if (branch instanceof BinaryOperationDensityFunction.AddSampler sum && sum.left() instanceof UpscaleDensityFunction.GeneralSampler width
                && sum.right() instanceof BinaryOperationDensityFunction.ScaleSampler scaled
                && scaled.left() instanceof BinaryOperationDensityFunction.Max m && linearCells(width)) {
            bias = width;
            factor = scaled.right();
            max = m;
        } else return false;
        if (!(max.left() instanceof UnaryOperationDensityFunction.AbsSampler absA && absA.input() instanceof UpscaleDensityFunction.GeneralSampler a
                && max.right() instanceof UnaryOperationDensityFunction.AbsSampler absB && absB.input() instanceof UpscaleDensityFunction.GeneralSampler b
                && linearCells(a) && linearCells(b)) || !supported(context, output, v)) return false;

        SamplingRegion grid = new SamplingRegion(v.sizeX() / 4 + 1, v.sizeY() / 8 + 1, v.sizeZ() / 4 + 1,
                v.minBlockX(), v.minBlockY(), v.minBlockZ(), 4, 8, 4);
        float[] dst = output.getElems();
        if (predicate == selector && bias != null) {
            // No cache owns the expanded predicate. Keep only the knots until we know
            // which intervals need the expensive branch. No child is sampled twice.
            // Preserve left-to-right fill order, including every child cache write. Only
            // expansion and pointwise arithmetic move past the other children.
            try (var primary = terrain == null ? null : context.allocateBufferFor(grid);
                 var gate = context.allocateBufferFor(grid)) {
                if (terrain != null) terrain.input().fill(context, primary, grid);
                selector.input().fill(context, gate, grid);
                boolean finiteGate = bounded(gate);
                if (finiteGate && hasActiveKnot(grid, gate.getElems(), lo, hi)) {
                    try (var widths = context.allocateBufferFor(grid); var left = context.allocateBufferFor(grid);
                         var right = context.allocateBufferFor(grid)) {
                        bias.input().fill(context, widths, grid);
                        a.input().fill(context, left, grid);
                        b.input().fill(context, right, grid);
                        if (bounded(left) && bounded(right) && bounded(widths)) {
                            boolean nativeSize = v.sizeX() == 16 && v.sizeY() == 384 && v.sizeZ() == 16
                                    && Math.abs(factor) <= 16f && Float.isFinite(flat);
                            if (nativeSize && primary != null && bounded(primary)
                                    && kernel.fill(primary.getElems(), gate.getElems(), widths.getElems(), left.getElems(),
                                    right.getElems(), dst, lo, hi, flat, factor, addZero ? 0f : -0f)) return true;
                            if (!nativeSize || !(output instanceof INativeSampleBuffer nativeOutput)
                                    || !nativeOutput.c2me$ridge5x49x5(gate.getElems(), widths.getElems(), left.getElems(),
                                    right.getElems(), dst, lo, hi, flat, factor)) {
                                intervals(v, grid, dst, gate.getElems(), widths.getElems(),
                                        left.getElems(), right.getElems(), lo, hi, flat, factor);
                            }
                        } else {
                            expand(selector, output, v, gate, grid);
                            dense(context, grid, v, dst, a, left, b, right, bias, widths, lo, hi, flat, factor);
                        }
                    }
                } else {
                    // A far-face knot need not appear in the output. Prove that all
                    // interpolated samples choose the constant before skipping any child.
                    if (primary != null && finiteGate && Float.isFinite(flat) && bounded(primary)
                            && output instanceof INativeSampleBuffer nativeOutput
                            && nativeOutput.c2me$flatMinimum(primary.getElems(), gate.getElems(), dst,
                            lo, hi, flat, addZero ? 0f : -0f)) return true;
                    expand(selector, output, v, gate, grid);
                    finishExpanded(context, output, v, grid, bias, a, b, lo, hi, flat, factor);
                }
                if (primary != null) mergePrimary(context, output, v, terrain, primary, grid, addZero);
                return true;
            }
        }
        predicate.fill(context, output, v);
        finishExpanded(context, output, v, grid, bias, a, b, lo, hi, flat, factor);
        return true;
    }

    // A cold fallback after consuming the left child must use its actual samples, never repeat its fill.
    private static void mergePrimary(SamplingContext context, SampleBuffer output, SamplingRegion v,
                                     UpscaleDensityFunction.GeneralSampler terrain, SampleBuffer primary,
                                     SamplingRegion grid, boolean addZero) {
        try (var expanded = context.allocateBufferFor(v)) {
            expand(terrain, expanded, v, primary, grid);
            for (int i = 0; i < output.count(); i++) {
                float c = Math.clamp(expanded.get(i), -1f, 1f);
                float left = c / 2f - MathHelper.cube(c) / 24f;
                float right = output.get(i);
                float result = right < left ? right : left;
                output.set(i, addZero ? result + 0f : result);
            }
        }
    }

    private static void finishExpanded(SamplingContext context, SampleBuffer output, SamplingRegion v, SamplingRegion grid,
                                       UpscaleDensityFunction.GeneralSampler bias, UpscaleDensityFunction.GeneralSampler a,
                                       UpscaleDensityFunction.GeneralSampler b, float lo, float hi, float flat, float factor) {
        float[] dst = output.getElems();
        int i = 0;
        while (i < output.count() && dst[i] >= lo && dst[i] < hi) ++i;
        if (i == output.count()) {
            output.fill(flat);
            return;
        }
        // Never sample a leaf twice, even on the cold fallback. The grid, origin, stride and
        // encounter order are precisely those of the aligned INTERPOLATE_LINEAR axis plans.
        try (var widths = bias == null ? null : context.allocateBufferFor(grid);
             var left = context.allocateBufferFor(grid); var right = context.allocateBufferFor(grid)) {
            if (bias != null) bias.input().fill(context, widths, grid);
            a.input().fill(context, left, grid);
            b.input().fill(context, right, grid);
            if (!bounded(left) || !bounded(right) || (widths != null && !bounded(widths))) {
                dense(context, grid, v, dst, a, left, b, right, bias, widths, lo, hi, flat, factor);
            } else {
                pull(v, grid, dst, left.getElems(), right.getElems(),
                        widths == null ? null : widths.getElems(), lo, hi, flat, factor);
            }
        }
    }

    private static void expand(UpscaleDensityFunction.GeneralSampler source, SampleBuffer dst, SamplingRegion v, SampleBuffer src, SamplingRegion grid) {
        Upscaler.upscale(source.upscalerCache(), plan(grid.sizeX(), grid.minBlockX(), 4),
                plan(grid.sizeY(), grid.minBlockY(), 8), plan(grid.sizeZ(), grid.minBlockZ(), 4), dst, v, src, grid);
    }

    // Only interior knots are guaranteed to appear verbatim in the output. A knot on the
    // far face alone does not justify evaluating the other three samplers.
    private static boolean hasActiveKnot(SamplingRegion g, float[] p, float lo, float hi) {
        for (int x = 0; x < g.sizeX() - 1; ++x) for (int z = 0; z < g.sizeZ() - 1; ++z) {
            int start = x * g.getStrideX() + z * g.getStrideZ();
            for (int i = start, end = start + g.sizeY() - 1; i < end; i++) {
                if (!(p[i] >= lo && p[i] < hi)) return true;
            }
        }
        return false;
    }

    private static void intervals(SamplingRegion v, SamplingRegion grid, float[] dst, float[] p, float[] w,
                                  float[] a, float[] b, float lo, float hi, float flat, float factor) {
        int dx = grid.getStrideX(), dz = grid.getStrideZ(), pos = 0;
        for (int x = 0; x < v.sizeX(); ++x) for (int z = 0; z < v.sizeZ(); ++z) {
            float fx = (x & 3) * .25f, fz = (z & 3) * .25f;
            int src = (x >> 2) * dx + (z >> 2) * dz;
            float upper = xz(p, src, dx, dz, fx, fz);
            boolean carry = false;
            float a1 = 0, b1 = 0, w1 = 0;
            for (int end = pos + v.sizeY(); pos < end; pos += 8, ++src) {
                float lower = upper;
                upper = xz(p, src + 1, dx, dz, fx, fz);
                float slope = (upper - lower) * .125f;
                // The affine sequence is monotone even after float rounding. Lane 7,
                // not the next cell's lower face, is the endpoint of this interval.
                float last = lower + slope * 7;
                if (lower >= lo && lower < hi && last >= lo && last < hi) {
                    java.util.Arrays.fill(dst, pos, pos + 8, flat);
                    carry = false;
                    continue;
                }
                float a0 = carry ? a1 : xz(a, src, dx, dz, fx, fz);
                float b0 = carry ? b1 : xz(b, src, dx, dz, fx, fz);
                float w0 = carry ? w1 : xz(w, src, dx, dz, fx, fz);
                a1 = xz(a, src + 1, dx, dz, fx, fz);
                b1 = xz(b, src + 1, dx, dz, fx, fz);
                w1 = xz(w, src + 1, dx, dz, fx, fz);
                carry = true;
                float da = (a1 - a0) * .125f, db = (b1 - b0) * .125f, dw = (w1 - w0) * .125f;
                boolean all = (lower >= hi && last >= hi) || (lower < lo && last < lo);
                for (int j = 0; j < 8; j++) {
                    if (!all) {
                        float value = lower + slope * j;
                        if (value >= lo && value < hi) {
                            dst[pos + j] = flat;
                            continue;
                        }
                    }
                    dst[pos + j] = (w0 + dw * j) + Math.max(Math.abs(a0 + da * j), Math.abs(b0 + db * j)) * factor;
                }
            }
        }
    }

    private static boolean supported(SamplingContext context, SampleBuffer out, SamplingRegion v) {
        if (v.stepBlockX() != 1 || v.stepBlockZ() != 1 || v.stepBlockY() != 1
                || ((v.minBlockX() | v.minBlockZ() | v.sizeX() | v.sizeZ()) & 3) != 0
                || ((v.minBlockY() | v.sizeY()) & 7) != 0 || v.sizeX() < 4 || v.sizeY() < 8 || v.sizeZ() < 4
                || v.sizeX() > 256 || v.sizeZ() > 256 || v.sizeY() > 4096) return false;
        // Axis.tryGetAxisPlan derives the last cell from the final block. If
        // that addition wraps, a regular cell count is not equivalent.
        return VolumeBuffers.validLayout(v) && VolumeBuffers.supported(context, out, v.getVolume());
    }

    private static boolean bounded(SampleBuffer src) {
        float[] array = src.getElems();
        for (int i = 0; i < src.count(); ++i) if (!(Math.abs(array[i]) <= 0x1p120F)) return false;
        return true;
    }

    private static void pull(SamplingRegion v, SamplingRegion grid, float[] dst, float[] a, float[] b, float[] w,
                             float lo, float hi, float flat, float factor) {
        int dx = grid.getStrideX(), dz = grid.getStrideZ(), pos = 0;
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
    private static void dense(SamplingContext ctx, SamplingRegion grid, SamplingRegion v, float[] dst,
                              UpscaleDensityFunction.GeneralSampler a, SampleBuffer av, UpscaleDensityFunction.GeneralSampler b, SampleBuffer bv, UpscaleDensityFunction.GeneralSampler w, SampleBuffer wv,
                              float lo, float hi, float flat, float factor) {
        var x = plan(grid.sizeX(), grid.minBlockX(), 4);
        var y = plan(grid.sizeY(), grid.minBlockY(), 8);
        var z = plan(grid.sizeZ(), grid.minBlockZ(), 4);
        try (var left = ctx.allocateBufferFor(v); var right = ctx.allocateBufferFor(v);
             var width = w == null ? null : ctx.allocateBufferFor(v)) {
            if (w != null) Upscaler.upscale(w.upscalerCache(), x, y, z, width, v, wv, grid);
            Upscaler.upscale(a.upscalerCache(), x, y, z, left, v, av, grid);
            Upscaler.upscale(b.upscalerCache(), x, y, z, right, v, bv, grid);
            for (int i = 0; i < v.getVolume(); ++i) {
                float peak = Math.abs(left.get(i)), other = Math.abs(right.get(i));
                if (other > peak) peak = other;
                dst[i] = dst[i] >= lo && dst[i] < hi ? flat
                        : w == null ? factor - peak : width.get(i) + peak * factor;
            }
        }
    }
}
