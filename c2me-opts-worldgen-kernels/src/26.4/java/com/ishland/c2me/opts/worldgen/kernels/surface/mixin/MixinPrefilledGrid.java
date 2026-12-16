// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.surface.mixin;

import com.ishland.c2me.opts.worldgen.kernels.surface.OreWitness;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(targets="net.minecraft.world.level.levelgen.material.MaterialRuleContext$PrefillableDensityGetter", remap=false)
public abstract class MixinPrefilledGrid implements OreWitness.Grid {
    @Shadow @Final private boolean is2d;
    @Shadow @Final private DensityVolume prefillVolume;
    @Shadow private DensityBuffer prefillBuffer;

    @Override public DensityVolume c2me$volume() { return is2d ? null : prefillVolume; }
    @Override public DensityBuffer c2me$buffer() { return prefillBuffer; }
}
