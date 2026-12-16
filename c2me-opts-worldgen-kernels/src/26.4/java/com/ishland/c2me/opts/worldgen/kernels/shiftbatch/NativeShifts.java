// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.shiftbatch;

import com.ishland.c2me.opts.natives_math.common.Bindings;
import com.ishland.c2me.opts.natives_math.common.ducks.LatticedNoiseSamplerExtension;
import com.ishland.c2me.opts.natives_math.common.ducks.SampleBufferExtension;
import com.ishland.c2me.opts.worldgen.kernels.buffers.VolumeBuffers;
import com.ishland.c2me.opts.worldgen.kernels.cave.PerlinLayers;
import com.ishland.c2me.opts.worldgen.kernels.lattice.NativeVolumes;
import com.ishland.c2me.opts.worldgen.kernels.shiftbatch.mixin.NoiseOffsets;
import net.minecraft.SharedConstants;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

import java.lang.foreign.MemorySegment;

final class NativeShifts {
    private NativeShifts() {}

    static boolean apply(SamplerContext context, PerlinLayers layers, DensityVolume v,
                         DensityBuffer x, DensityBuffer y, DensityBuffer z, double xzScale, double yScale) {
        if (!(x instanceof SampleBufferExtension) || SharedConstants.DEBUG_ENABLE_FARLANDS
                || v.size() < 8 || !VolumeBuffers.supported(context, x, v.size())
                || Math.abs(xzScale) > 0x1p16 || Math.abs(yScale) > 0x1p16
                || !NativeVolumes.validLayout(v)
                || !bounded(x) || !bounded(z) || (y != null && !bounded(y))) return false;
        // Vanilla stored shift X in the result. C requires a disjoint accumulation
        // target. Borrow one from the same arena, never copy or resample the shifts.
        try (var scratch = context.acquireBuffer(v)) {
            scratch.fill(0);
            MemorySegment target = segment(scratch);
            MemorySegment sx = segment(x), sy = y == null ? MemorySegment.NULL : segment(y), sz = segment(z);
            for (int i = 0; i < layers.size(); i++) {
                PerlinLayers.Layer layer = layers.get(i);
                var offsets = (NoiseOffsets) layer.noise();
                var lattice = (LatticedNoiseSamplerExtension) layer.noise();
                Bindings.c2me_natives_noise_perlin_sample_shifted_base_area(lattice.c2me$getFusedPermutationTableForNative(),
                        offsets.c2me$offsetX(), offsets.c2me$offsetY(), offsets.c2me$offsetZ(), target,
                        v.sizeX(), v.sizeY(), v.sizeZ(), v.minBlockX(), v.minBlockY(), v.minBlockZ(),
                        v.stepBlockX(), v.stepBlockY(), v.stepBlockZ(), xzScale, yScale, sx, sy, sz,
                        layer.frequency(), layer.frequency(), layer.amplitude());
            }
            x.copyFrom(scratch);
        }
        return true;
    }

    // Beyond this range an unusual shift can saturate the integer conversion
    // in GradientNoise.wrap, which is not what the C kernel's floor does.
    private static boolean bounded(DensityBuffer buffer) {
        float[] shifts = buffer.asArrayUnsafe();
        for (int i = 0; i < buffer.size(); ++i) if (!(Math.abs(shifts[i]) <= 0x1p28f)) return false;
        return true;
    }

    private static MemorySegment segment(DensityBuffer buffer) {
        return ((SampleBufferExtension) buffer).c2me$getHeapBackedMemorySegment();
    }
}
