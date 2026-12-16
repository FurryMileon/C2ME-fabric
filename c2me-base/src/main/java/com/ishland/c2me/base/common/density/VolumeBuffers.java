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

package com.ishland.c2me.base.common.density;

import com.ishland.c2me.base.mixin.density.SamplerArena;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.SampleBufferPool;
import net.minecraft.world.gen.sampler.SampleBufferProvider;
import net.minecraft.world.gen.sampler.SamplingContext;

public final class VolumeBuffers {
    private VolumeBuffers() {}

    // Changing the shape/lifetime of intermediate buffers is local to these arenas.
    // A custom buffer may intercept writes or alias storage, so leave it untouched.
    public static boolean supported(SamplingContext context, SampleBuffer output, int size) {
        if (context.getClass() != SamplingContext.class || size <= 0 || size != output.count()
                || (output.getClass() != SampleBuffer.class && output.getClass() != PooledSampleBuffer.class)) return false;
        SampleBufferProvider arena = ((SamplerArena) context).c2me$volumeArena();
        return arena == SampleBufferProvider.UNPOOLED || arena.getClass() == SampleBufferPool.class;
    }

    // The bindings receive raw heap segments and 32-bit coordinates. Validate
    // the actual product and the last index before calling either area kernel.
    public static boolean validLayout(SamplingRegion v) {
        return v.sizeX() > 0 && v.sizeY() > 0 && v.sizeZ() > 0
                && (long) v.sizeX() * v.sizeY() <= Integer.MAX_VALUE / v.sizeZ()
                && axis(v.minBlockX(), v.stepBlockX(), v.sizeX())
                && axis(v.minBlockY(), v.stepBlockY(), v.sizeY())
                && axis(v.minBlockZ(), v.stepBlockZ(), v.sizeZ());
    }

    private static boolean axis(int origin, int step, int count) {
        long distance = (long) step * (count - 1);
        return step > 0 && distance <= Integer.MAX_VALUE && origin + distance <= Integer.MAX_VALUE;
    }
}
