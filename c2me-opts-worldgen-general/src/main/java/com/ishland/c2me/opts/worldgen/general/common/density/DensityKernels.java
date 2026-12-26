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

package com.ishland.c2me.opts.worldgen.general.common.density;

import com.ishland.c2me.base.common.theinterface.INativeSampleBuffer;
import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.ModuleEntryPoint;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.Upscaler;
import net.minecraft.world.gen.densityfunction.UpscaleDensityFunction;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;

import static net.minecraft.world.gen.densityfunction.UpscaleDensityFunction.Mode.INTERPOLATE_LINEAR;
import static net.minecraft.world.gen.densityfunction.UpscaleDensityFunction.Mode.NEAREST_NEIGHBOR;

public final class DensityKernels {
    // Ridge and vein evaluation also bypass the vanilla upscaler. All three
    // callers must opt out together when another mod changes the interpolation.
    public static final boolean PLAIN_INTERPOLATION = ModuleEntryPoint.optimizeInterpolation
            && WorldgenMixins.unmodified(UpscaleDensityFunction.GeneralSampler.class,
            UpscaleDensityFunction.Axis.class, Upscaler.class, Upscaler.AxisPlan.class, Upscaler.Cache.class);

    private DensityKernels() {
    }

    public static boolean upscaleLinearY(Upscaler.AxisPlan x, Upscaler.AxisPlan y, Upscaler.AxisPlan z,
                                         SampleBuffer output, SamplingRegion outVolume,
                                         SampleBuffer input, SamplingRegion inVolume) {
        if (!PLAIN_INTERPOLATION || y.mode() != INTERPOLATE_LINEAR
                || !matchesAxis(x, inVolume.sizeX(), outVolume.sizeX())
                || !matchesAxis(y, inVolume.sizeY(), outVolume.sizeY())
                || !matchesAxis(z, inVolume.sizeZ(), outVolume.sizeZ())) {
            return false;
        }

        int inSize = checkedSize(inVolume);
        float[] src = exactArray(input, inSize);
        float[] dst = exactArray(output, checkedSize(outVolume));
        if (src == null || dst == null || src == dst) return false;

        // Keep nonfinite inputs and inputs that might overflow intermediate arithmetic on vanilla's path.
        for (int i = 0; i < inSize; i++) {
            if (!(Math.abs(src[i]) <= 0x1.0p120F)) return false;
        }

        int cellX = x.cellSize();
        int cellY = y.cellSize();
        int cellZ = z.cellSize();
        int firstY = -y.minCellOutput();
        int firstZ = -z.minCellOutput();
        boolean linearX = x.mode() == INTERPOLATE_LINEAR;
        boolean linearZ = z.mode() == INTERPOLATE_LINEAR;
        int strideX = inVolume.getStrideX();
        int strideZ = inVolume.getStrideZ();
        int lastX = inVolume.sizeX() - 1;
        int lastY = inVolume.sizeY() - 1;
        int lastZ = inVolume.sizeZ() - 1;
        int height = outVolume.sizeY();
        if (linearX && linearZ && cellX == 4 && cellY == 8 && cellZ == 4
                && x.minCellOutput() == 0 && firstY == 0 && firstZ == 0
                && lastX == 4 && lastY == 48 && lastZ == 4 && strideX == 245 && strideZ == 49
                && outVolume.sizeX() == 16 && height == 384 && outVolume.sizeZ() == 16
                && input instanceof INativeSampleBuffer nativeInput && nativeInput.c2me$upscale5x49x5(src, dst)) {
            return true;
        }
        float invY = 1.0F / cellY;
        int write = 0;

        // In X/Z/Y storage order, keep one column hot and reuse its upper Y sample as the next cell's lower sample.
        for (int ox = 0, cx = 0, tx = -x.minCellOutput(); ox < outVolume.sizeX(); ox++) {
            int baseX = cx * strideX;
            int dx = linearX && cx != lastX ? strideX : 0;
            float wx = linearX ? (float) tx / cellX : 0.0F;
            float ux = 1.0F - wx;
            for (int oz = 0, cz = 0, tz = firstZ; oz < outVolume.sizeZ(); oz++) {
                int base = baseX + cz * strideZ;
                int dz = linearZ && cz != lastZ ? strideZ : 0;
                float wz = linearZ ? (float) tz / cellZ : 0.0F;
                fillColumn(dst, write, write + height, src, base, base + lastY, dx, dz,
                        linearX, linearZ, ux, wx, 1.0F - wz, wz, invY, firstY, cellY);
                write += height;
                if (++tz == cellZ) {
                    tz = 0;
                    cz++;
                }
            }
            if (++tx == cellX) {
                tx = 0;
                cx++;
            }
        }
        return true;
    }

    private static boolean matchesAxis(Upscaler.AxisPlan plan, int samples, int size) {
        int cell = plan.cellSize();
        int start = plan.minCellOutput();
        int cells = plan.cellOutputCount();
        long end = start + (long) cell * cells;
        return (plan.mode() == INTERPOLATE_LINEAR || plan.mode() == NEAREST_NEIGHBOR)
                && cell > 0 && start <= 0 && start > -cell && cells > 0
                && plan.cellSampleCount() == samples && cells <= samples
                && end >= size && end - cell < size;
    }

    private static void fillColumn(float[] dst, int write, int end, float[] src, int read, int last,
                                   int dx, int dz, boolean linearX, boolean linearZ,
                                   float ux, float wx, float uz, float wz, float invY, int y, int cellY) {
        float lower = interpolateXZ(src, read, dx, dz, linearX, linearZ, ux, wx, uz, wz);
        // Complete vertical cells: keep each upper endpoint for the next row. Retain
        // the multiply by zero: assigning lower would differ for negative zero.
        if (cellY == 8 && y == 0 && end - write == (long) (last - read) * 8) {
            while (read < last) {
                float upper = interpolateXZ(src, ++read, dx, dz, linearX, linearZ, ux, wx, uz, wz);
                float slope = (upper - lower) * 0.125F;
                dst[write] = lower + slope * 0F;
                dst[write + 1] = lower + slope;
                dst[write + 2] = lower + slope * 2F;
                dst[write + 3] = lower + slope * 3F;
                dst[write + 4] = lower + slope * 4F;
                dst[write + 5] = lower + slope * 5F;
                dst[write + 6] = lower + slope * 6F;
                dst[write + 7] = lower + slope * 7F;
                lower = upper;
                write += 8;
            }
            return;
        }
        while (write < end) {
            float upper = read == last ? lower : interpolateXZ(src, ++read, dx, dz, linearX, linearZ, ux, wx, uz, wz);
            // Vanilla's Y linear path rounds the slope before multiplying by the integer cell offset.
            float slope = (upper - lower) * invY;
            int count = Math.min(end - write, cellY - y);
            int base = write - y;
            int stop = y + count;
            for (; y < stop; y++) {
                dst[base + y] = lower + slope * (float) y;
            }
            write += count;
            y = 0;
            lower = upper;
        }
    }

    private static float interpolateXZ(float[] src, int read, int dx, int dz, boolean linearX, boolean linearZ,
                                       float ux, float wx, float uz, float wz) {
        float a = src[read];
        if (linearX) a = ux * a + wx * src[read + dx];
        if (!linearZ) return a;
        float b = src[read + dz];
        if (linearX) b = ux * b + wx * src[read + dz + dx];
        return uz * a + wz * b;
    }

    public static boolean mergeRange(SampleBuffer output, PooledSampleBuffer input, PooledSampleBuffer other,
                                     int size, int from, boolean firstInRange, float minInclusive, float maxExclusive) {
        float[] dst = exactArray(output, size);
        float[] predicate = exactArray(input, size);
        float[] alternate = exactArray(other, size);
        if (dst == null || predicate == null || alternate == null
                || dst == predicate || dst == alternate || predicate == alternate) {
            return false;
        }

        if (firstInRange) {
            for (int i = from; i < size; i++) {
                float value = predicate[i];
                if (!(value >= minInclusive && value < maxExclusive)) dst[i] = alternate[i];
            }
        } else {
            for (int i = from; i < size; i++) {
                float value = predicate[i];
                if (value >= minInclusive && value < maxExclusive) dst[i] = alternate[i];
            }
        }
        return true;
    }

    private static int checkedSize(SamplingRegion volume) {
        long plane = (long) volume.sizeX() * volume.sizeY();
        if (plane > Integer.MAX_VALUE) return -1;
        long size = plane * volume.sizeZ();
        return size <= Integer.MAX_VALUE ? (int) size : -1;
    }

    private static float[] exactArray(SampleBuffer buffer, int size) {
        if (size < 0 || buffer == null) return null;
        Class<?> type = buffer.getClass();
        if ((type != SampleBuffer.class && type != PooledSampleBuffer.class) || buffer.count() != size) return null;
        float[] array = buffer.getElems();
        return size <= array.length ? array : null;
    }
}
