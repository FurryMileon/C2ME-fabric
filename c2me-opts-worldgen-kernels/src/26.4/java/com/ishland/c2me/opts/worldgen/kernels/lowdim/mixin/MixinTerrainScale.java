// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.lowdim.mixin;

import com.ishland.c2me.opts.worldgen.kernels.lowdim.TerrainPlanes;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.op.BinaryFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.UnaryFunction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BinaryFunction.ConstMulSampler.class, remap = false)
public abstract class MixinTerrainScale {
    @Shadow @Final private DensitySampler left;
    @Shadow @Final private float right;

    @Inject(method = "sampleVolume", at = @At("HEAD"), cancellable = true)
    private void c2me$fillTerrainPlanes(SamplerContext context, DensityBuffer output, DensityVolume volume,
                                       CallbackInfo ci) {
        if (right == 4.0F && left instanceof UnaryFunction.LeakyReLUSampler activation
                && TerrainPlanes.fill(activation, context, output, volume)) ci.cancel();
    }
}
