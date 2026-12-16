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

package com.ishland.c2me.opts.worldgen.general.common.shift;

import com.ishland.c2me.base.common.density.VolumeBuffers;
import com.ishland.c2me.base.common.theinterface.INativePerlinSampler;
import com.ishland.c2me.base.common.theinterface.INativeSampleBuffer;
import com.ishland.c2me.opts.worldgen.general.common.cave.PerlinLayers;
import com.ishland.c2me.opts.worldgen.general.mixin.shift.NoiseOffsets;
import net.minecraft.SharedConstants;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.SamplingContext;

import java.lang.foreign.MemorySegment;

final class NativeShifts {
    private NativeShifts() {}

    static boolean apply(SamplingContext context, PerlinLayers layers, SamplingRegion v,
                         SampleBuffer x, SampleBuffer y, SampleBuffer z, double xzScale, double yScale) {
        // Every layer uses the same exact Perlin class; one sampler capability check suffices.
        if (!(x instanceof INativeSampleBuffer shiftX) || SharedConstants.DEBUG_ENABLE_FARLANDS
                || v.getVolume() < 8 || !VolumeBuffers.supported(context, x, v.getVolume())
                || Math.abs(xzScale) > 0x1p16 || Math.abs(yScale) > 0x1p16
                || !VolumeBuffers.validLayout(v) || !(layers.get(0).noise() instanceof INativePerlinSampler)
                || !bounded(x) || !bounded(z) || (y != null && !bounded(y))) return false;
        // Vanilla stored shift X in the result. C requires a disjoint accumulation
        // target. Borrow one from the same arena, never copy or resample the shifts.
        try (var scratch = context.allocateBufferFor(v)) {
            scratch.fill(0);
            MemorySegment target = segment(scratch);
            MemorySegment sx = shiftX.c2me$getHeapBackedMemorySegment(), sy = y == null ? MemorySegment.NULL : segment(y),
                    sz = segment(z);
            for (int i = 0; i < layers.size(); i++) {
                var layer = layers.get(i);
                var noise = layer.noise();
                var offsets = (NoiseOffsets) noise;
                var lattice = (INativePerlinSampler) noise;
                double frequency = layer.frequency();
                lattice.c2me$addNativeShiftedPerlinArea(offsets.c2me$offsetX(), offsets.c2me$offsetY(), offsets.c2me$offsetZ(), target,
                        v.sizeX(), v.sizeY(), v.sizeZ(), v.minBlockX(), v.minBlockY(), v.minBlockZ(),
                        v.stepBlockX(), v.stepBlockY(), v.stepBlockZ(), xzScale, yScale, sx, sy, sz,
                        frequency, frequency, layer.amplitude());
            }
            x.copyFrom(scratch);
        }
        return true;
    }

    // Beyond this range an unusual shift can saturate the integer conversion
    // in GradientNoise.wrap, which is not what the C kernel's floor does.
    private static boolean bounded(SampleBuffer buffer) {
        float[] shifts = buffer.getElems();
        for (int i = 0; i < buffer.count(); ++i) if (!(Math.abs(shifts[i]) <= 0x1p28f)) return false;
        return true;
    }

    private static MemorySegment segment(SampleBuffer buffer) {
        return ((INativeSampleBuffer) buffer).c2me$getHeapBackedMemorySegment();
    }
}
