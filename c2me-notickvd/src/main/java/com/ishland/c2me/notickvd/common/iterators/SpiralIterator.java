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

import java.util.NoSuchElementException;

public class SpiralIterator implements ChunkIterator {

    private final int originX, originZ;
    private final int radius;
    private final long total;
    private int ring = 1;
    private int offsetX = 1;
    private int offsetZ;
    private long currentIndex;

    public SpiralIterator(int originX, int originZ, int radius) {
        this.originX = originX;
        this.originZ = originZ;
        this.radius = radius;
        this.total = (radius * 2L + 1) * (radius * 2L + 1);
    }

    @Override
    public boolean hasNext() {
        return this.currentIndex < this.total;
    }

    @Override
    public ChunkPos next() {
        if (!hasNext()) {
            throw new NoSuchElementException();
        }

        final long index = this.currentIndex++;
        if (index == 0) {
            return new ChunkPos(this.originX, this.originZ);
        }
        // Pair opposite chunks so partial rings don't favor one side of the player.
        if ((index & 1L) != 0) {
            return new ChunkPos(this.originX + this.offsetX, this.originZ + this.offsetZ);
        }

        final ChunkPos opposite = new ChunkPos(this.originX - this.offsetX, this.originZ - this.offsetZ);
        if (this.offsetZ > -this.ring) {
            this.offsetZ--;
        } else if (this.offsetX > -this.ring) {
            this.offsetX--;
        } else {
            this.ring++;
            this.offsetX = this.ring;
            this.offsetZ = this.ring - 1;
        }
        return opposite;
    }

    @Override
    public long remaining() {
        return this.total - this.currentIndex;
    }

    @Override
    public long total() {
        return this.total;
    }

    @Override
    public int originX() {
        return this.originX;
    }

    @Override
    public int originZ() {
        return this.originZ;
    }

    @Override
    public int radius() {
        return this.radius;
    }
}
