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

import com.ishland.c2me.base.common.RegionDeflater;
import com.ishland.c2me.opts.natives_math.ModuleEntryPoint;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;

/** No pinned heap arrays during compression. No per-chunk allocations of native memory. */
final class NativeRegionDeflater extends RegionDeflater {
    static final class Pool {
        private final MethodHandle init, compress;
        private final int bytes;
        // Unloads arrive in waves. Keep enough slots that a burst of workers doesn't
        // switch to the slower JDK compressor. Allocate only on demand, with a hard cap.
        private static final int LIMIT = Math.clamp(Runtime.getRuntime().availableProcessors(), 8, 32);
        private final ArrayBlockingQueue<NativeRegionDeflater> idle = new ArrayBlockingQueue<>(LIMIT);
        private final AtomicInteger available = new AtomicInteger(LIMIT);

        Pool(SymbolLookup library, Linker linker) throws Throwable {
            MethodHandle size = linker.downcallHandle(library.find("c2me_zlib_size").orElseThrow(),
                    FunctionDescriptor.of(JAVA_INT));
            init = linker.downcallHandle(library.find("c2me_zlib_init").orElseThrow(),
                    FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT));
            compress = linker.downcallHandle(library.find("c2me_zlib_compress").orElseThrow(),
                    FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT));
            bytes = (int) size.invokeExact();
            if (bytes <= 0 || bytes > 2 * 1024 * 1024) throw new IllegalStateException("Invalid workspace size");
        }

        RegionDeflater acquire() {
            NativeRegionDeflater result = idle.poll();
            if (result != null) return result;
            int permits = available.get();
            if (permits == 0 || !available.compareAndSet(permits, permits - 1)) return null;
            try {
                return new NativeRegionDeflater(this);
            } catch (Throwable failure) {
                if (failure instanceof VirtualMachineError error && !(error instanceof OutOfMemoryError)) throw error;
                // Keep this slot disabled after a failed allocation. The caller
                // falls back to the standard region stream without waiting.
                return null;
            }
        }
    }

    private final Pool pool;
    private final MemorySegment state, input, output;

    private NativeRegionDeflater(Pool pool) throws Throwable {
        this.pool = pool;
        var arena = Arena.ofAuto();
        state = arena.allocate(pool.bytes, 64);
        input = arena.allocate(MAX_INPUT, 64);
        output = arena.allocate(MAX_OUTPUT, 64);
        int level = ModuleEntryPoint.fastDeflate ? 1 : 5;
        if ((int) pool.init.invokeExact(state, pool.bytes, level) != 1) throw new IllegalStateException("zlib init failed");
    }

    @Override public byte[] compress(byte[] data, int length, int header) {
        if (length < 0 || length > MAX_INPUT) return null;
        MemorySegment.copy(MemorySegment.ofArray(data), 0, input, 0, length);
        int n;
        try {
            n = (int) pool.compress.invokeExact(state, input, length, output, MAX_OUTPUT);
        } catch (LinkageError unavailable) {
            return null;
        } catch (Throwable failure) {
            if (failure instanceof Error error) throw error;
            return null;
        }
        if (n <= 0 || n > MAX_OUTPUT) return null;
        byte[] record = new byte[header + n];
        MemorySegment.copy(output, 0, MemorySegment.ofArray(record), header, n);
        return record;
    }

    @Override public void close() {
        pool.idle.add(this);
    }
}
