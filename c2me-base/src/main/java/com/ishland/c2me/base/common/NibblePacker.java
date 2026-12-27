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

package com.ishland.c2me.base.common;

import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;

/** Optional native packing of 4096 four-bit palette indices, supplied by the CPU module. */
public final class NibblePacker {
    public static volatile NibblePacker provider;
    private final MethodHandle pack;

    public NibblePacker(MethodHandle pack) {
        this.pack = pack;
    }

    /** Returns the number of used ids and lists them in encounter order. No heap address escapes. */
    public int pack(long[] source, long[] stored, byte[] order) {
        if (source.length != 256 || stored.length != 256 || source == stored || order.length != 16) {
            throw new IllegalArgumentException("Expected one four-bit section");
        }
        try {
            return (int) pack.invokeExact(MemorySegment.ofArray(source), MemorySegment.ofArray(stored),
                    MemorySegment.ofArray(order));
        } catch (Error | RuntimeException e) {
            throw e;
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }
}
