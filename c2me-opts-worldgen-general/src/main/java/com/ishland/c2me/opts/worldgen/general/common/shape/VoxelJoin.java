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

package com.ishland.c2me.opts.worldgen.general.common.shape;

import net.minecraft.util.function.BooleanBiFunction;
import net.minecraft.util.shape.PairList;
import net.minecraft.util.shape.VoxelSet;

import java.util.Arrays;
import java.util.BitSet;

/**
 * The cell loop of BitSetVoxelSet.combine without three nested callbacks per cell. Merged grids mostly
 * repeat source cells, so a repeated x slice or y row is copied as runs of bits.
 */
public final class VoxelJoin {
    private static final int ABSENT = Integer.MIN_VALUE;

    private final int[] first;
    private final int[] second;

    private VoxelJoin(PairList points) {
        final int length = points.size() - 1;
        final int[] a = this.first = new int[length];
        final int[] b = this.second = new int[length];
        Arrays.fill(a, ABSENT);
        points.forEachPair((x, y, index) -> {
            a[index] = x;
            b[index] = y;
            return true;
        });
    }

    private boolean repeats(int index) {
        return index > 0 && this.first[index] == this.first[index - 1] && this.second[index] == this.second[index - 1];
    }

    /** Fills out, sized to the merged grid, and returns minX, minY, minZ, maxX, maxY, maxZ (inclusive). */
    public static int[] combine(BitSet out, VoxelSet a, VoxelSet b, PairList xPoints, PairList yPoints,
                                PairList zPoints, BooleanBiFunction function) {
        final VoxelJoin x = new VoxelJoin(xPoints);
        final VoxelJoin y = new VoxelJoin(yPoints);
        final VoxelJoin z = new VoxelJoin(zPoints);
        final int sizeY = y.first.length;
        final int sizeZ = z.first.length;
        // Indexed by (in a) * 2 + (in b).
        final boolean[] result = {function.apply(false, false), function.apply(false, true),
                function.apply(true, false), function.apply(true, true)};
        final int[] bounds = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE,
                Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        final int slice = sizeY * sizeZ;
        for (int i = 0; i < x.first.length; i++) {
            if (x.first[i] == ABSENT) continue;
            if (x.repeats(i)) {
                if (copy(out, (i - 1) * slice, slice)) bounds[3] = i;
                continue;
            }
            for (int j = 0; j < sizeY; j++) {
                if (y.first[j] == ABSENT) continue;
                final int row = (i * sizeY + j) * sizeZ;
                if (y.repeats(j)) {
                    if (copy(out, row - sizeZ, sizeZ)) {
                        bounds[0] = Math.min(bounds[0], i);
                        bounds[3] = i;
                        bounds[4] = Math.max(bounds[4], j);
                    }
                    continue;
                }
                int start = -1;
                for (int k = 0; k <= sizeZ; k++) {
                    final boolean set = k < sizeZ && z.first[k] != ABSENT && result[
                            (a.inBoundsAndContains(x.first[i], y.first[j], z.first[k]) ? 2 : 0)
                                    + (b.inBoundsAndContains(x.second[i], y.second[j], z.second[k]) ? 1 : 0)];
                    if (set) {
                        if (start < 0) start = k;
                    } else if (start >= 0) {
                        out.set(row + start, row + k);
                        bounds[0] = Math.min(bounds[0], i);
                        bounds[1] = Math.min(bounds[1], j);
                        bounds[2] = Math.min(bounds[2], start);
                        bounds[3] = i;
                        bounds[4] = Math.max(bounds[4], j);
                        bounds[5] = Math.max(bounds[5], k - 1);
                        start = -1;
                    }
                }
            }
        }
        return bounds;
    }

    // Append the run of bits starting at from once more, right after itself. A repeat widens no
    // bound but the x or y maximum, which the caller updates.
    private static boolean copy(BitSet bits, int from, int length) {
        final int end = from + length;
        boolean any = false;
        for (int start = bits.nextSetBit(from); start >= 0 && start < end; ) {
            final int stop = Math.min(bits.nextClearBit(start), end);
            bits.set(start + length, stop + length);
            any = true;
            start = bits.nextSetBit(stop);
        }
        return any;
    }
}
