// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.columns.mixin;

import com.ishland.c2me.opts.worldgen.kernels.columns.ColumnGradient;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="net.minecraft.world.level.levelgen.densityfunction.generator.GradientFunction$ClampedSampler", remap=false)
public abstract class MixinClampedSampler implements ColumnGradient {
    @Inject(method="sampleVolume", at=@At("HEAD"), cancellable=true)
    private void c2me$fillColumns(SamplerContext context, DensityBuffer output, DensityVolume volume, CallbackInfo ci) {
        if (axis() != Direction.Axis.Y || !ColumnGradient.contiguous(volume, output)) return;
        float[] data = output.asArrayUnsafe();
        int height = volume.sizeY();
        for (int y = 0; y < height; ++y) data[y] = compute(volume.blockY(y));
        // Y is contiguous. Copy only initialized values, including the final partial run.
        for (int copied = height, size = volume.size(); copied < size;) {
            int run = Math.min(copied, size - copied);
            System.arraycopy(data, 0, data, copied, run);
            copied += run;
        }
        ci.cancel();
    }
}
