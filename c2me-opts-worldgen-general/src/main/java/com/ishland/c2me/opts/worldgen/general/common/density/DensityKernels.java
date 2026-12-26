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

package com.ishland.c2me.opts.worldgen.general.common.density;

import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;

public final class DensityKernels {

    private DensityKernels() {
    }

    public static boolean mergeRange(SampleBuffer output, PooledSampleBuffer input, PooledSampleBuffer other,
                                     int size, int from, boolean firstInRange, float minInclusive, float maxExclusive) {
        float[] dst = exactArray(output, size);
        float[] predicate = exactArray(input, size);
        float[] alternate = exactArray(other, size);
        if (dst == null || predicate == null || alternate == null
                || dst == predicate || dst == alternate || predicate == alternate) {
            return false;
        }

        if (firstInRange) {
            for (int i = from; i < size; i++) {
                float value = predicate[i];
                if (!(value >= minInclusive && value < maxExclusive)) dst[i] = alternate[i];
            }
        } else {
            for (int i = from; i < size; i++) {
                float value = predicate[i];
                if (value >= minInclusive && value < maxExclusive) dst[i] = alternate[i];
            }
        }
        return true;
    }

    private static float[] exactArray(SampleBuffer buffer, int size) {
        if (size < 0 || buffer == null) return null;
        Class<?> type = buffer.getClass();
        if ((type != SampleBuffer.class && type != PooledSampleBuffer.class) || buffer.count() != size) return null;
        float[] array = buffer.getElems();
        return size <= array.length ? array : null;
    }
}
