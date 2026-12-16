// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.density.mixin;

import com.ishland.c2me.opts.worldgen.kernels.density.DensityKernels;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.op.upscale.Upscaler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "net.minecraft.world.level.levelgen.densityfunction.op.upscale.UpscaleFunction$Sampler", remap = false)
public abstract class MixinUpscaleSampler {
    @Redirect(method = "sampleAndUpscale", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/levelgen/densityfunction/op/upscale/Upscaler;upscale("
                    + "Lnet/minecraft/world/level/levelgen/densityfunction/op/upscale/Upscaler$Cache;"
                    + "Lnet/minecraft/world/level/levelgen/densityfunction/op/upscale/Upscaler$AxisPlan;"
                    + "Lnet/minecraft/world/level/levelgen/densityfunction/op/upscale/Upscaler$AxisPlan;"
                    + "Lnet/minecraft/world/level/levelgen/densityfunction/op/upscale/Upscaler$AxisPlan;"
                    + "Lnet/minecraft/world/level/levelgen/densityfunction/DensityBuffer;"
                    + "Lnet/minecraft/world/level/levelgen/densityfunction/DensityVolume;"
                    + "Lnet/minecraft/world/level/levelgen/densityfunction/DensityBuffer;"
                    + "Lnet/minecraft/world/level/levelgen/densityfunction/DensityVolume;)V"), require = 1)
    private void c2me$upscaleDensityColumns(Upscaler.Cache cache, Upscaler.AxisPlan x, Upscaler.AxisPlan y, Upscaler.AxisPlan z,
                                            DensityBuffer output, DensityVolume outputVolume,
                                            DensityBuffer input, DensityVolume inputVolume) {
        if (!DensityKernels.upscaleLinearY(x, y, z, output, outputVolume, input, inputVolume)) {
            Upscaler.upscale(cache, x, y, z, output, outputVolume, input, inputVolume);
        }
    }
}
