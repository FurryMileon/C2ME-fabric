// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.lattice;

import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;

public interface SmearedVolumeAccess {
    void c2me$addSmearedLatticeVolume(DensityBuffer output, DensityVolume volume, double scaleXz, double scaleY,
                                    float amplitude, double fudgeYScale);
}
