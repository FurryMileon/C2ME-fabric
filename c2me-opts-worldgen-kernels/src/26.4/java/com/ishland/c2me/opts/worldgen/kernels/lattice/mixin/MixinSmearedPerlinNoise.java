// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.lattice.mixin;

import com.ishland.c2me.opts.worldgen.kernels.lattice.PerlinLattice;
import com.ishland.c2me.opts.worldgen.kernels.lattice.SmearedVolumeAccess;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.synth.SmearedPerlinNoise;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = SmearedPerlinNoise.class, remap = false)
public abstract class MixinSmearedPerlinNoise {
    @Shadow @Final private double fudgeYScale;

    @WrapMethod(method = "addToVolume", require = 1)
    private void c2me$addLatticeVolume(DensityBuffer output, DensityVolume volume, double scaleXz, double scaleY,
                                       float amplitude, Operation<Void> original) {
        if (((Object) this).getClass() != SmearedPerlinNoise.class || !PerlinLattice.supported(output, volume, scaleXz, scaleY)) {
            original.call(output, volume, scaleXz, scaleY, amplitude);
            return;
        }
        ((SmearedVolumeAccess) this).c2me$addSmearedLatticeVolume(output, volume, scaleXz, scaleY, amplitude,
                this.fudgeYScale);
    }
}
