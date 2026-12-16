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

package com.ishland.c2me.opts.worldgen.general.common.fiddle;

public final class CachedBiomeFiddle {

    private static final long ZERO_DISTANCE_BITS = 0x3000_0000_0000_0000L; // raw bits of 2^-255

    private CachedBiomeFiddle() {
    }

    /**
     * Finds two or four consecutive y samples in one vanilla interpolation cell.
     * Each winner occupies three bits, starting with the lowest y in the low bits.
     */
    public static int nearestColumn(double[] fiddle, int base, int ySize, double x, double y, double z,
                                    boolean fullColumn) {
        final int zStride = 3 * ySize;
        final int xStride = 6 * zStride;
        final int start = 3 * base;
        long best0 = Long.MAX_VALUE;
        long best1 = Long.MAX_VALUE;
        long best2 = Long.MAX_VALUE;
        long best3 = Long.MAX_VALUE;

        // The two consecutive corners differ only in z; their x/y offsets and index prefix are shared.
        for (int corner = 0; corner < 8; corner += 2) {
            final int i0 = start + (corner >>> 2) * xStride + ((corner >>> 1) & 1) * 3;
            final int i1 = i0 + zStride;
            final double dx = (corner & 4) == 0 ? x : x - 1.0;
            final double dy = (corner & 2) == 0 ? y : y - 1.0;
            final double xx0 = square(dx + fiddle[i0]);
            final double xx1 = square(dx + fiddle[i1]);
            final double zz0 = square(z + fiddle[i0 + 2]);
            final double zz1 = square((z - 1.0) + fiddle[i1 + 2]);
            final double jitterY0 = fiddle[i0 + 1];
            final double jitterY1 = fiddle[i1 + 1];
            best0 = Math.min(best0, bestOfPair(corner, dy, xx0, xx1, zz0, zz1, jitterY0, jitterY1));
            best1 = Math.min(best1, bestOfPair(corner, dy + 0.25, xx0, xx1, zz0, zz1, jitterY0, jitterY1));
            if (fullColumn) {
                best2 = Math.min(best2, bestOfPair(corner, dy + 0.5, xx0, xx1, zz0, zz1, jitterY0, jitterY1));
                best3 = Math.min(best3, bestOfPair(corner, dy + 0.75, xx0, xx1, zz0, zz1, jitterY0, jitterY1));
            }
        }

        int winners = (int) (best0 & 7) | ((int) (best1 & 7) << 3);
        if (fullColumn) {
            winners |= ((int) (best2 & 7) << 6) | ((int) (best3 & 7) << 9);
        }
        return winners;
    }

    private static long bestOfPair(int corner, double dy, double xx0, double xx1,
                                   double zz0, double zz1, double jitterY0, double jitterY1) {
        // Match CachedChunkBiomeResolver's addition order even for distances one ULP apart.
        final long a = key((xx0 + square(dy + jitterY0)) + zz0, corner);
        final long b = key((xx1 + square(dy + jitterY1)) + zz1, corner + 1);
        return Math.min(a, b);
    }

    private static long key(double distance, int corner) {
        // Quarter steps plus 0.9 * n/1024 jitter give nonzero scores far above 2^-255 and below 7.
        // Raw double bits for [2^-255, 2^257) map in order to signed longs when shifted left by 3.
        // Map zero to the bottom of that interval, then use the low bits for the vanilla tie-breaker.
        return (Math.max(Double.doubleToRawLongBits(distance), ZERO_DISTANCE_BITS) << 3) | corner;
    }

    private static double square(double x) {
        return x * x;
    }
}
