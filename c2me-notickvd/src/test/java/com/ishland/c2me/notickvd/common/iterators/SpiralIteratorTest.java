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

package com.ishland.c2me.notickvd.common.iterators;

import net.minecraft.util.math.ChunkPos;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.NoSuchElementException;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpiralIteratorTest {
    @Test
    void visitsExactlyTheSquareInBalancedOutwardRings() {
        for (int radius : new int[]{1, 2, 6, 17}) {
            assertSquare(radius);
        }
    }

    @Test
    void radiusZeroOnlyYieldsTheOrigin() {
        assertSquare(0);
    }

    private static void assertSquare(int radius) {
        int originX = -13;
        int originZ = 19;
        SpiralIterator iterator = new SpiralIterator(originX, originZ, radius);
        Set<ChunkPos> expected = new HashSet<>();
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                expected.add(new ChunkPos(originX + x, originZ + z));
            }
        }
        int count = expected.size();
        assertEquals(count, iterator.total());
        assertEquals(count, iterator.remaining());

        long sumX = 0;
        long sumZ = 0;
        int previousRing = 0;
        int previousX = 0;
        int previousZ = 0;
        int emitted = 0;
        while (iterator.hasNext()) {
            ChunkPos position = iterator.next();
            assertTrue(expected.remove(position), () -> "unexpected or repeated position " + position);
            int x = position.x() - originX;
            int z = position.z() - originZ;
            int ring = Math.max(Math.abs(x), Math.abs(z));
            assertTrue(ring >= previousRing);
            if (emitted == 0) {
                assertEquals(0, ring);
            } else if (emitted % 2 == 0) {
                assertEquals(-previousX, x);
                assertEquals(-previousZ, z);
            }
            sumX += x;
            sumZ += z;
            emitted++;
            if (emitted % 2 == 1) {
                assertTrue(Math.hypot(sumX, sumZ) <= emitted, "paired prefix centroid must stay within one chunk");
            }
            assertEquals(count - emitted, iterator.remaining());
            previousRing = ring;
            previousX = x;
            previousZ = z;
        }
        assertTrue(expected.isEmpty(), () -> "unvisited positions " + expected);
        assertThrows(NoSuchElementException.class, iterator::next);
    }
}
