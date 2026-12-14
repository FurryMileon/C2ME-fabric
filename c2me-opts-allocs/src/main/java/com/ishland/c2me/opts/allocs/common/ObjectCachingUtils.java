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

package com.ishland.c2me.opts.allocs.common;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.SampleBufferPool;

import java.lang.ref.WeakReference;
import java.util.BitSet;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.Supplier;

public class ObjectCachingUtils {

    private static final IntFunction<BitSet> bitSetConstructor = BitSet::new;

    public static final ThreadLocal<Int2ObjectOpenHashMap<BitSet>> BITSETS = ThreadLocal.withInitial(Int2ObjectOpenHashMap::new);
    public static final ThreadLocal<WeakReference<SampleBufferPool>> SAMPLE_POOL = ThreadLocal.withInitial(() -> null);

    public static final ScopedValue<IntFunction<SampleBuffer>> POOLED_SAMPLE_BUFFER_ALLOCATOR = ScopedValue.newInstance();
    private static final ThreadLocal<MaterialBuffers> MATERIAL_BUFFERS = ThreadLocal.withInitial(MaterialBuffers::new);

    // A surface rule keeps its prefilled volumes until the last block of the chunk.
    // Bound retention to four Overworld-sized volumes (1.5 MiB per terrain worker).
    private static final class MaterialBuffers implements IntFunction<SampleBuffer> {
        private final Thread owner = Thread.currentThread();
        private final SampleBuffer[] slots = new SampleBuffer[4];
        private int used;

        @Override
        public SampleBuffer apply(int count) {
            if (Thread.currentThread() != owner || used == slots.length || count > 16 * 384 * 16) {
                return SampleBuffer.withCount(count);
            }
            int i = used++;
            SampleBuffer buffer = slots[i];
            // Terrain is truncated at the highest occupied column; neighbouring chunks
            // rarely have the same height. Retain the high-water mark, not the slice.
            if (buffer == null || buffer.count() < count) return slots[i] = SampleBuffer.withCount(count);
            if (buffer.count() != count) buffer = buffer.limit(count);
            buffer.fill(0.0F);
            return buffer;
        }
    }

    public static <T> T withMaterialBuffers(Supplier<T> terrain) {
        // Nested terrain builds share the outer high-water mark, never its live slots.
        if (POOLED_SAMPLE_BUFFER_ALLOCATOR.isBound()) return terrain.get();
        MaterialBuffers buffers = MATERIAL_BUFFERS.get();
        try {
            return ScopedValue.where(POOLED_SAMPLE_BUFFER_ALLOCATOR, buffers).call(terrain::get);
        } finally {
            buffers.used = 0;
        }
    }

    public static final ThreadLocal<LocalCounts> LOCAL_COUNTS = ThreadLocal.withInitial(LocalCounts::new);

    public static final class LocalCounts implements IntConsumer {
        private final int[] counts = new int[256];
        private final int[] ids = new int[256];
        private int size;

        @Override
        public void accept(int id) {
            if (counts[id]++ == 0) ids[size++] = id;
        }

        public void copyTo(it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap target) {
            for (int i = 0; i < size; i++) target.addTo(ids[i], counts[ids[i]]);
        }

        public void clear() {
            while (size > 0) counts[ids[--size]] = 0;
        }
    }

    public static final ThreadLocal<PaletteIndices> PALETTE_INDICES = ThreadLocal.withInitial(PaletteIndices::new);

    public static final class PaletteIndices {
        private int[] blocks;
        private int[] biomes;
        private boolean packing;
        private boolean borrowed;

        public boolean begin() {
            if (packing) return false;
            packing = true;
            return true;
        }

        public int[] take(int count) {
            // repack is shared with loading. Never lend outside serialize or twice
            // within a call, including recursive palette callbacks.
            if (!packing || borrowed) return null;
            borrowed = true;
            // PaletteStorage.writePaletteIndices overwrites all entries.
            if (count == 4096) return blocks == null ? (blocks = new int[4096]) : blocks;
            if (count == 64) return biomes == null ? (biomes = new int[64]) : biomes;
            return null;
        }

        public void end() {
            borrowed = false;
            packing = false;
        }
    }

    private ObjectCachingUtils() {
    }

    public static BitSet getCachedOrNewBitSet(int bits) {
        final BitSet bitSet = BITSETS.get().computeIfAbsent(bits, bitSetConstructor);
        bitSet.clear();
        return bitSet;
    }

    private static SampleBufferPool createSampleBufferPool() {
        return new SampleBufferPool(32);
    }

    public static SampleBufferPool borrowCachedOrNewSampleBufferPool() {
        WeakReference<SampleBufferPool> weakReference = SAMPLE_POOL.get();
        SampleBufferPool pool = weakReference != null ? weakReference.get() : null;
        SAMPLE_POOL.set(null);
        if (pool != null) {
            return pool;
        }
        return createSampleBufferPool();
    }

    public static void returnCachedSampleBufferPool(SampleBufferPool pool) {
        SAMPLE_POOL.set(new WeakReference<>(pool));
    }

}
