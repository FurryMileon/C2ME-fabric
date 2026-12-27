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

import com.ishland.c2me.base.common.theinterface.INativePerlinSampler;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BOOLEAN;
import static java.lang.foreign.ValueLayout.JAVA_DOUBLE;
import static java.lang.foreign.ValueLayout.JAVA_FLOAT;
import static java.lang.foreign.ValueLayout.JAVA_INT;

/** Heap-backed perlin_layer_t array. Prepared once, then read concurrently with no native pointers retained. */
public final class PerlinStack implements INativePerlinSampler.Stack {
    private static final int LAYER_BYTES = 1000;
    private static final MethodHandle PREPARE = bind("prepare_layer", FunctionDescriptor.ofVoid(ADDRESS, ADDRESS,
            JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_FLOAT, JAVA_DOUBLE));
    private static final MethodHandle SAMPLE = bind("sample_stack", FunctionDescriptor.of(JAVA_BOOLEAN,
            ADDRESS, JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT));

    private static MethodHandle bind(String name, FunctionDescriptor descriptor) {
        return NativeLoader.lookup.find("c2me_natives_perlin_" + name + NativeLoader.currentMachineTarget.getSuffix())
                .map(address -> NativeLoader.linker.downcallHandle(address, descriptor, Linker.Option.critical(true)))
                .orElse(null);
    }

    private final MemorySegment layers;
    private final int count;

    private PerlinStack(int count) {
        this.count = count;
        this.layers = MemorySegment.ofArray(new double[count * (LAYER_BYTES / Double.BYTES)]);
    }

    public static INativePerlinSampler.Stack allocate(int count) {
        // Bound the critical downcall to an ordinary game stack, not an arbitrary pack's octave count.
        return PREPARE != null && SAMPLE != null && count > 0 && count <= 16 ? new PerlinStack(count) : null;
    }

    @Override
    public void prepare(int index, byte[] permutation, double ox, double oy, double oz, double xz, double y,
                        float amplitude, double smear) {
        MemorySegment layer = layers.asSlice(index * (long) LAYER_BYTES, LAYER_BYTES);
        MemorySegment perm = MemorySegment.ofArray(permutation).asSlice(0, 256);
        try {
            PREPARE.invokeExact(layer, perm, ox, oy, oz, xz, y, amplitude, smear);
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    @Override
    public boolean sample(MemorySegment output, int nx, int nz, int x, int z) {
        if (nx < 1 || nx > 5 || nz < 1 || nz > 5 || output.byteSize() < nx * nz * 49L * Float.BYTES
                || x > Integer.MAX_VALUE - 16 || z > Integer.MAX_VALUE - 16) return false;
        try {
            return (boolean) SAMPLE.invokeExact(layers, count, output, nx, nz, x, z);
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }
}
