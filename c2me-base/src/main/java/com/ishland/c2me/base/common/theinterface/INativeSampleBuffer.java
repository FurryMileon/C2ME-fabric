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

/** Optional access to a sample buffer's existing heap-backed float storage for native kernels. */
public interface INativeSampleBuffer {

    MemorySegment c2me$getHeapBackedMemorySegment();

    /** Returns false without touching the output if the native kernel isn't available. */
    default boolean c2me$upscale5x49x5(float[] input, float[] output) {
        return false;
    }

    /** False if unavailable or the interpolated gate needs the ridge branch. */
    default boolean c2me$flatMinimum(float[] terrain, float[] gate, float[] output,
                                     float lo, float hi, float flat, float zero) {
        return false;
    }

    default boolean c2me$ridge5x49x5(float[] predicate, float[] width, float[] a, float[] b, float[] output,
                                      float lo, float hi, float flat, float factor) {
        return false;
    }

}
