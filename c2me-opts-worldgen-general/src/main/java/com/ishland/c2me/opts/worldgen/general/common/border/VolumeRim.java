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

package com.ishland.c2me.opts.worldgen.general.common.border;

import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReferenceArray;

/** A bounded face table owned by one immutable, coordinate-only calculation. */
public final class VolumeRim {
    private static final int WIDTH = 5, HEIGHT = 49, MIN_Y = -64;
    private static final int STEP_XZ = 4, STEP_Y = 8, CHUNK_WIDTH = 16;
    private static final int FACE_SIZE = WIDTH * HEIGHT, VOLUME_SIZE = WIDTH * FACE_SIZE;
    private static final int SLOTS = 128, SLOT_MASK = SLOTS - 1;
    private static final int MIN_X = 1, MAX_X = 2, MIN_Z = 4, MAX_Z = 8;
    private static final long EMPTY = 0, BUSY = 1;
    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    private final AtomicReferenceArray<Face> faces = new AtomicReferenceArray<>(2 * SLOTS);

    @FunctionalInterface
    public interface Kernel<C> {
        /**
         * Complete every sample in the supplied grid synchronously and do not retain its buffer.
         * The caller's output is passed unchanged on a miss; cropped scratch starts unspecified.
         * Each point's result must be independent of crop and all per-request state in scope.
         */
        void sample(C scope, SampleBuffer dst, SamplingRegion volume, boolean clipped);
    }

    /**
     * Returns -1 if the call was left untouched, 0 for full sampling, or bits 1/2/4/8 for reused
     * min-X/max-X/min-Z/max-Z faces, respectively. Only completed output is published.
     * Calls may overlap; the caller must exclusively own its output during a call.
     */
    public <C> int sample(C scope, SampleBuffer output, SamplingRegion volume, Kernel<C> kernel) {
        if (volume.sizeX() != WIDTH || volume.sizeZ() != WIDTH || volume.sizeY() != HEIGHT
                || volume.stepBlockX() != STEP_XZ || volume.stepBlockY() != STEP_Y || volume.stepBlockZ() != STEP_XZ
                || volume.minBlockY() != MIN_Y || output.count() != VOLUME_SIZE
                || (output.getClass() != SampleBuffer.class && output.getClass() != PooledSampleBuffer.class)) return -1;
        int blockX = volume.minBlockX();
        int blockZ = volume.minBlockZ();
        if (((blockX | blockZ) & (CHUNK_WIDTH - 1)) != 0
                || blockX > Integer.MAX_VALUE - CHUNK_WIDTH || blockZ > Integer.MAX_VALUE - CHUNK_WIDTH) return -1;
        Scratch scratch = SCRATCH.get();
        if (scratch.inUse) return -1;

        // A face is keyed by its plane and the other axis's chunk start, with a separate
        // table for each orientation. Arithmetic shift keeps negative chunk coordinates;
        // the positive edge of (x,z) is the very same key as the negative edge of its neighbor.
        int x = blockX >> 4;
        int z = blockZ >> 4;
        long start = key(x, z);
        long endX = key(x + 1, z);
        long endZ = key(x, z + 1);
        Face minX = face(xSlot(x, z)), maxX = face(xSlot(x + 1, z));
        Face minZ = face(zSlot(x, z)), maxZ = face(zSlot(x, z + 1));
        float[] dst = output.getElems();
        int firstX = restore(minX, start, dst, 0, true, 0, WIDTH) ? 1 : 0;
        int lastX = restore(maxX, endX, dst, (WIDTH - 1) * FACE_SIZE, true, 0, WIDTH) ? WIDTH - 1 : WIDTH;
        int firstZ = restore(minZ, start, dst, 0, false, firstX, lastX) ? 1 : 0;
        int lastZ = restore(maxZ, endZ, dst, (WIDTH - 1) * HEIGHT, false, firstX, lastX) ? WIDTH - 1 : WIDTH;
        int mask = firstX * MIN_X | (WIDTH - lastX) * MAX_X | firstZ * MIN_Z | (WIDTH - lastZ) * MAX_Z;
        if (mask == 0) {
            kernel.sample(scope, output, volume, false);
        } else {
            sampleInterior(scope, kernel, scratch, dst, volume, firstX, lastX, firstZ, lastZ, mask);
        }
        if (firstX == 0) remember(minX, start, dst, 0, true);
        if (lastX == WIDTH) remember(maxX, endX, dst, (WIDTH - 1) * FACE_SIZE, true);
        if (firstZ == 0) remember(minZ, start, dst, 0, false);
        if (lastZ == WIDTH) remember(maxZ, endZ, dst, (WIDTH - 1) * HEIGHT, false);
        return mask;
    }

    private static <C> void sampleInterior(C scope, Kernel<C> kernel, Scratch scratch, float[] dst, SamplingRegion volume,
                                            int firstX, int lastX, int firstZ, int lastZ, int mask) {
        int nx = lastX - firstX;
        int nz = lastZ - firstZ;
        SamplingRegion part = scratch.volume(mask, nx, nz, volume.translateX(firstX), volume.translateZ(firstZ));
        SampleBuffer work = scratch.buffer(nx * nz);
        scratch.inUse = true;
        try {
            kernel.sample(scope, work, part, true);
            float[] src = work.getElems();
            int to = firstX * FACE_SIZE + firstZ * HEIGHT;
            int row = nz * HEIGHT;
            if (row == FACE_SIZE) System.arraycopy(src, 0, dst, to, nx * FACE_SIZE);
            else copyRows(src, 0, row, dst, to, FACE_SIZE, nx, row);
        } finally {
            scratch.inUse = false;
        }
    }

    // Both odd strides visit every slot along a row or a column. Skew successive
    // rows so publishing the next row does not evict its neighbour's pending face.
    private static int xSlot(int x, int z) {
        return (x * 3 + z * 5) & SLOT_MASK;
    }

    private static int zSlot(int x, int z) {
        return SLOTS + ((z * 3 + x * 5) & SLOT_MASK);
    }

    // Slots are installed once. Keep the reference, not the lease, across sampling.
    private Face face(int index) {
        Face face = faces.get(index);
        if (face != null) return face;
        Face created = new Face();
        Face previous = faces.compareAndExchange(index, null, created);
        return previous == null ? created : previous;
    }

    private static long key(int x, int z) {
        // Bias the low word. Eligible chunk coordinates (even the extra end plane)
        // are within signed 28 bits, so neither EMPTY nor BUSY can be a face key.
        return ((long) x << 32) | (0x8000_0000L + z);
    }

    private static boolean restore(Face face, long key, float[] dst, int start, boolean alongX, int firstX, int lastX) {
        if (face.get() != key || !face.compareAndSet(key, BUSY)) return false;
        try {
            if (alongX) System.arraycopy(face.values, 0, dst, start, FACE_SIZE);
            else copyRows(face.values, firstX * HEIGHT, HEIGHT, dst, start + firstX * FACE_SIZE,
                    FACE_SIZE, lastX - firstX, HEIGHT);
        } finally {
            face.lazySet(key);
        }
        return true;
    }

    private static void remember(Face face, long key, float[] src, int start, boolean alongX) {
        long previous = face.get();
        if (previous == key || previous == BUSY || !face.compareAndSet(previous, BUSY)) return;
        boolean copied = false;
        try {
            if (alongX) System.arraycopy(src, start, face.values, 0, FACE_SIZE);
            else copyRows(src, start, FACE_SIZE, face.values, 0, HEIGHT, WIDTH, HEIGHT);
            copied = true;
        } finally {
            face.lazySet(copied ? key : EMPTY);
        }
    }

    private static void copyRows(float[] src, int from, int srcStride, float[] dst, int to, int dstStride,
                                 int rows, int length) {
        for (int row = 0; row < rows; ++row, from += srcStride, to += dstStride) {
            System.arraycopy(src, from, dst, to, length);
        }
    }

    // The full key doubles as a try-only slot lease. The CAS acquires the previous
    // publication; releasing the key publishes all payload writes. No mutable array
    // escapes or gets read without the lease, and no lease spans a noise call.
    private static final class Face extends AtomicLong {
        private final float[] values = new float[FACE_SIZE];
    }

    // Scratch retains neither a calculation nor the caller's buffer. Each immutable
    // crop descriptor is shared by the worker's samplers visiting the same grid and mask.
    private static final class Scratch {
        private final SamplingRegion[] volumes = new SamplingRegion[16];
        private final SampleBuffer[] buffers = new SampleBuffer[WIDTH * (WIDTH - 1) + 1];
        private boolean inUse;

        private SamplingRegion volume(int mask, int nx, int nz, int x, int z) {
            SamplingRegion part = volumes[mask];
            if (part == null || part.minBlockX() != x || part.minBlockZ() != z) {
                volumes[mask] = part = new SamplingRegion(nx, HEIGHT, nz, x, MIN_Y, z, STEP_XZ, STEP_Y, STEP_XZ);
            }
            return part;
        }

        private SampleBuffer buffer(int columns) {
            SampleBuffer buffer = buffers[columns];
            if (buffer == null) buffers[columns] = buffer = SampleBuffer.withCount(columns * HEIGHT);
            return buffer;
        }
    }
}
