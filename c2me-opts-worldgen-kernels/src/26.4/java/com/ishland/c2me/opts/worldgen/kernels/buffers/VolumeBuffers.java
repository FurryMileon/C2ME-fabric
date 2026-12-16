// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.buffers;

import com.ishland.c2me.opts.worldgen.kernels.buffers.mixin.SamplerArena;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityBufferArena;
import net.minecraft.world.level.levelgen.densityfunction.DensityBufferPool;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;

public final class VolumeBuffers {
    private VolumeBuffers() {}

    // Changing the shape/lifetime of intermediate buffers is local to these arenas.
    // A custom buffer may intercept writes or alias storage, so leave it untouched.
    public static boolean supported(SamplerContext context, DensityBuffer output, int size) {
        if (context.getClass() != SamplerContext.class || size <= 0 || size != output.size()
                || (output.getClass() != DensityBuffer.class && output.getClass() != ScopedDensityBuffer.class)) return false;
        DensityBufferArena arena = ((SamplerArena) context).c2me$volumeArena();
        return arena == DensityBufferArena.GLOBAL || arena.getClass() == DensityBufferPool.class;
    }
}
