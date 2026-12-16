// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.columns;

import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;

public interface ColumnGradient {
    Direction.Axis axis();
    float compute(int coordinate);

    static boolean contiguous(DensityVolume volume, DensityBuffer output) {
        Class<?> type = output.getClass();
        return (type == DensityBuffer.class || type == ScopedDensityBuffer.class)
                && (long) volume.sizeX() * volume.sizeY() * volume.sizeZ() == output.size()
                && output.size() > 0 && output.capacity() >= output.size();
    }
}
