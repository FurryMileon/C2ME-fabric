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

package com.ishland.c2me.opts.worldgen.vanilla.common.disk;

final class DiskRows {
    static final int MAX_RADIUS = 8;
    private static final long LOW = 0x1111_1111_1111_1111L;
    private static final long HIGH = LOW << 3;
    private static final int[][] WIDTHS = new int[MAX_RADIUS + 1][];

    static {
        for (int r = 0; r <= MAX_RADIUS; r++) {
            int[] widths = WIDTHS[r] = new int[2 * r + 1];
            int dx = r;
            for (int dz = 0; dz <= r; dz++) {
                while (dx * dx + dz * dz > r * r) dx--;
                widths[r - dz] = widths[r + dz] = dx;
            }
        }
    }

    private DiskRows() {}

    static int halfWidth(int radius, int dz) { return WIDTHS[radius][radius + dz]; }

    static long columns(int from, int to) { return (LOW << (4 * from)) & (LOW >>> (4 * (15 - to))); }

    static int firstColumn(long lanes) { return Long.numberOfTrailingZeros(lanes) >>> 2; }

    static long candidates(long word, int targetIds, int paletteSize) {
        long mask = 0;
        if (paletteSize < 16) {
            // Keep unbound IDs as candidates so vanilla still diagnoses them. The high bit in
            // each nibble prevents a borrow from crossing between lanes during low-bit comparison.
            long lowAtLeast = (((word & ~HIGH) | HIGH) - (paletteSize & 7) * LOW) & HIGH;
            long high = word & HIGH;
            mask = (paletteSize < 8 ? lowAtLeast | high : lowAtLeast & high) >>> 3;
        }
        for (int ids = targetIds; ids != 0; ids &= ids - 1) {
            long diff = word ^ (LOW * Integer.numberOfTrailingZeros(ids));
            diff |= diff >>> 2;
            mask |= LOW & ~(diff | (diff >>> 1));
        }
        return mask;
    }
}
