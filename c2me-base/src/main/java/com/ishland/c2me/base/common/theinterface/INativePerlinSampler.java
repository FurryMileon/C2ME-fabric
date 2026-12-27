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

package com.ishland.c2me.base.common.theinterface;

import java.lang.foreign.MemorySegment;

/**
 * Optional native accumulation into an X-Z-Y array of heap-backed floats.
 * Callers must validate the layout, buffer sizes and numeric range for the selected kernel.
 */
public interface INativePerlinSampler {

    /** Optional prepared stack for Y=-64..320, step 8, and X/Z step 4. */
    Stack c2me$allocateStack(int layers);

    interface Stack {
        /** Called once per layer before the owning sampler is published. Zero smear denotes ordinary Perlin. */
        void prepare(int index, byte[] permutation, double ox, double oy, double oz, double xz, double y,
                     float amplitude, double smear);

        /** Accumulate into a cleared grid. On false the caller must clear any partial sum and use the normal path. */
        boolean sample(MemorySegment output, int nx, int nz, int x, int z);
    }

    /** {@code smear} is used only for the legacy kernel. */
    void c2me$addNativePerlinArea(double originX, double originY, double originZ, MemorySegment output,
                                 int sizeX, int sizeY, int sizeZ,
                                 int minBlockX, int minBlockY, int minBlockZ,
                                 int stepBlockX, int stepBlockY, int stepBlockZ,
                                 double scaleXz, double scaleY, float outputScale, boolean legacy, double smear);

    /** Shift buffers use the same layout and must not overlap output. Absent Y uses {@link MemorySegment#NULL}. */
    void c2me$addNativeShiftedPerlinArea(double originX, double originY, double originZ, MemorySegment output,
                                        int sizeX, int sizeY, int sizeZ,
                                        int minBlockX, int minBlockY, int minBlockZ,
                                        int stepBlockX, int stepBlockY, int stepBlockZ,
                                        double preScaleXz, double preScaleY,
                                        MemorySegment shiftX, MemorySegment shiftY, MemorySegment shiftZ,
                                        double scaleXz, double scaleY, float outputScale);

}
