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

package com.ishland.c2me.opts.natives_math.common;

import com.ishland.c2me.base.common.theinterface.INativeSampleBuffer;
import com.ishland.c2me.base.common.util.WorldgenMixins;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;

import java.lang.foreign.MemorySegment;

/** When the element loops of the combining density samplers can run in the CPU library. */
public final class BufferKernels {
    private BufferKernels() {}

    // Short buffers are cheaper to walk than to call out for.
    private static final int WORTH_A_CALL = 64;

    public static boolean plain(Class<?> sampler) {
        return Bindings.BUFFER_KERNELS
                && WorldgenMixins.unmodified(sampler, SampleBuffer.class, PooledSampleBuffer.class);
    }

    public static boolean fits(SampleBuffer output) {
        return output.count() >= WORTH_A_CALL && vanilla(output);
    }

    public static boolean vanilla(SampleBuffer buffer) {
        Class<?> type = buffer.getClass();
        return (type == SampleBuffer.class || type == PooledSampleBuffer.class) && buffer instanceof INativeSampleBuffer;
    }

    public static MemorySegment segment(SampleBuffer buffer) {
        return ((INativeSampleBuffer) buffer).c2me$getHeapBackedMemorySegment();
    }
}
