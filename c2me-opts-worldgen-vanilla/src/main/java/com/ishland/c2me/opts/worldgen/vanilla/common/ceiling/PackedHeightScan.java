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

package com.ishland.c2me.opts.worldgen.vanilla.common.ceiling;

public final class PackedHeightScan {
    public static final int BITS = 9;
    public static final int MAX_OFFSET = (1 << BITS) - 1;
    private static final int LANES = Long.SIZE / BITS;
    // Seven lanes occupy exactly the 63 low bits; compare their high bits independently.
    private static final long ONES = Long.MAX_VALUE / MAX_OFFSET;
    private static final long HIGH = ONES << (BITS - 1);

    private PackedHeightScan() {}

    /** Scan a nonempty chunk-local rectangle in stock nine-bit SimpleBitStorage. */
    public static boolean matches(long[] words, int xFrom, int zFrom, int xTo, int zTo,
                                  int floorY, int minY, int maxY) {
        long minOffset = (long) minY - floorY;
        long maxOffset = (long) maxY - floorY;
        if (minOffset > MAX_OFFSET || maxOffset < 0 || minOffset > maxOffset) return false;
        int lower = (int) Math.max(0, minOffset);
        int upper = (int) Math.min(MAX_OFFSET, maxOffset);

        int start = (zFrom << 4) + xFrom;
        // Low ores usually match in the very first column.
        int first = (int) (words[start / LANES] >>> ((start % LANES) * BITS)) & MAX_OFFSET;
        if (first >= lower && first <= upper) return true;

        long minimum = lower * ONES;
        long reverseMaximum = (MAX_OFFSET - upper) * ONES;
        int width = xTo - xFrom + 1;
        int lastRow = (zTo << 4) + xFrom;
        if (width == 16) {
            // Full rows have no gaps between them in packed storage.
            width += lastRow - start;
            lastRow = start;
        }
        for (int row = start; row <= lastRow; row += 16) {
            int end = row + width - 1;
            int word = row / LANES;
            int lastWord = end / LANES;
            long mask = HIGH << ((row % LANES) * BITS);
            for (; word < lastWord; ++word) {
                if (matchesWord(words[word], mask, minimum, reverseMaximum)) return true;
                mask = HIGH;
            }
            mask &= HIGH >>> ((LANES - 1 - end % LANES) * BITS);
            if (matchesWord(words[lastWord], mask, minimum, reverseMaximum)) return true;
        }
        return false;
    }

    private static boolean matchesWord(long word, long mask, long minimum, long reverseMaximum) {
        long candidates = atLeast(word, minimum) & mask;
        // Within each lane, value <= upper iff ~value >= ~upper.
        return candidates != 0 && (reverseMaximum == 0 || (candidates & atLeast(~word, reverseMaximum)) != 0);
    }

    private static long atLeast(long word, long threshold) {
        // With the top bit set in each lane, subtracting its low-byte threshold cannot borrow
        // from the next lane. Use that comparison only where the original top bits agree.
        long lowComparison = (word | HIGH) - (threshold & ~HIGH);
        return ((word & ~threshold) | (lowComparison & ~(word ^ threshold))) & HIGH;
    }
}
