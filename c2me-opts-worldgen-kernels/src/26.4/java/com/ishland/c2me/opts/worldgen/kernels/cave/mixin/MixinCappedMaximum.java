// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.cave.mixin;

import com.ishland.c2me.opts.worldgen.kernels.cave.CaveBand;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.op.BinaryFunction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// ClampFunction.compileSampler removes the redundant lower bound in spaghetti_2d.
@Mixin(value = BinaryFunction.ConstMinSampler.class, remap = false)
public abstract class MixinCappedMaximum {
    @Shadow @Final private DensitySampler left;
    @Shadow @Final private float right;

    @Inject(method = "sampleVolume", at = @At("HEAD"), cancellable = true)
    private void c2me$pruneCaves(SamplerContext context, DensityBuffer output, DensityVolume volume, CallbackInfo ci) {
        if (right == 1.0f && left instanceof BinaryFunction.MaxSampler max
                && CaveBand.sample(max, context, output, volume)) ci.cancel();
    }
}
