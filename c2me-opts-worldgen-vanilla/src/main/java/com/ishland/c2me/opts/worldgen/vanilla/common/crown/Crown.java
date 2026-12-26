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

package com.ishland.c2me.opts.worldgen.vanilla.common.crown;

import net.minecraft.structure.StructureTemplate;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelSet;
import net.minecraft.world.WorldAccess;

import java.util.Arrays;
import java.util.BitSet;

public final class Crown {
    private static final ThreadLocal<Crown> SCOPED = new ThreadLocal<>();

    private VoxelSet active;
    private long[] lines;
    private int xSize;
    private int ySize;
    private int zSize;

    Crown() {}

    public static boolean updateTreeEdges(WorldAccess level, int flags, VoxelSet shape, BitSet occupied,
                                          int x, int y, int z) {
        Crown crown = SCOPED.get();
        if (crown == null) {
            crown = new Crown();
            SCOPED.set(crown);
        }
        // A nested tree must not overwrite masks that an outer neighbor callback is still using.
        if (crown.active != null || !crown.prepare(shape, occupied)) return false;

        crown.active = shape;
        try {
            StructureTemplate.updateCorner(level, flags, shape, x, y, z);
        } finally {
            crown.active = null;
        }
        return true;
    }

    public static boolean emitTreeFaces(VoxelSet shape, VoxelSet.PositionConsumer consumer) {
        Crown crown = SCOPED.get();
        if (crown == null || shape == null || crown.active != shape) return false;
        crown.emit(consumer);
        return true;
    }

    boolean prepare(VoxelSet shape, BitSet occupied) {
        int sx = shape.getXSize();
        int sy = shape.getYSize();
        int sz = shape.getZSize();
        // Leave bit 63 free for the closing transition from the last voxel.
        if (sx <= 0 || sy <= 0 || sz <= 0 || sx >= 64 || sy >= 64 || sz >= 64 || sx * sy * sz > 32768) {
            return false;
        }
        int length = occupied.length();
        if (length == 0) {
            this.xSize = 0;
            return true;
        }
        if (length > sx * sy * sz
                || shape.getMin(Direction.Axis.X) < 0 || shape.getMax(Direction.Axis.X) > sx
                || shape.getMin(Direction.Axis.Y) < 0 || shape.getMax(Direction.Axis.Y) > sy
                || shape.getMin(Direction.Axis.Z) < 0 || shape.getMax(Direction.Axis.Z) > sz) {
            return false;
        }

        int yStart = sx * sy;
        int xStart = yStart + sz * sx;
        int count = xStart + sy * sz;
        long[] lines = this.lines;
        if (lines == null || lines.length < count) {
            this.lines = lines = new long[Integer.highestOneBit(count - 1) << 1];
        } else {
            Arrays.fill(lines, yStart, count, 0L);
        }

        // The stock BitSet has consecutive Z bits. Decode each occupied voxel once and transpose it into the other axes.
        int bit = occupied.nextSetBit(0);
        int row = 0;
        int rowStart = 0;
        for (int x = 0; x < sx; ++x) {
            long xBit = 1L << x;
            for (int y = 0, xBase = xStart; y < sy; ++y, xBase += sz) {
                long yBit = 1L << y;
                int rowEnd = rowStart + sz;
                long zMask = 0L;
                while (bit >= 0 && bit < rowEnd) {
                    int z = bit - rowStart;
                    zMask |= 1L << z;
                    lines[yStart + z * sx + x] |= yBit;
                    lines[xBase + z] |= xBit;
                    bit = occupied.nextSetBit(bit + 1);
                }
                lines[row++] = zMask;
                rowStart = rowEnd;
            }
        }
        this.xSize = sx;
        this.ySize = sy;
        this.zSize = sz;
        return true;
    }

    void emit(VoxelSet.PositionConsumer consumer) {
        int sx = this.xSize;
        if (sx == 0) return;
        int sy = this.ySize;
        int sz = this.zSize;
        long[] lines = this.lines;
        int row = 0;

        // Match the Z, Y, X passes of VoxelSet.forEachDirection down to the row and boundary order.
        // Each run contributes two transition bits, including the closing transition at bit 63.
        for (int x = 0; x < sx; ++x) {
            for (int y = 0; y < sy; ++y) {
                long mask = lines[row++];
                for (long edges = mask ^ (mask << 1); edges != 0; edges &= edges - 1) {
                    int start = Long.numberOfTrailingZeros(edges);
                    edges &= edges - 1;
                    consumer.accept(Direction.NORTH, x, y, start);
                    consumer.accept(Direction.SOUTH, x, y, Long.numberOfTrailingZeros(edges) - 1);
                }
            }
        }
        for (int z = 0; z < sz; ++z) {
            for (int x = 0; x < sx; ++x) {
                long mask = lines[row++];
                for (long edges = mask ^ (mask << 1); edges != 0; edges &= edges - 1) {
                    int start = Long.numberOfTrailingZeros(edges);
                    edges &= edges - 1;
                    consumer.accept(Direction.DOWN, x, start, z);
                    consumer.accept(Direction.UP, x, Long.numberOfTrailingZeros(edges) - 1, z);
                }
            }
        }
        for (int y = 0; y < sy; ++y) {
            for (int z = 0; z < sz; ++z) {
                long mask = lines[row++];
                for (long edges = mask ^ (mask << 1); edges != 0; edges &= edges - 1) {
                    int start = Long.numberOfTrailingZeros(edges);
                    edges &= edges - 1;
                    consumer.accept(Direction.WEST, start, y, z);
                    consumer.accept(Direction.EAST, Long.numberOfTrailingZeros(edges) - 1, y, z);
                }
            }
        }
    }
}
