// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.blend.mixin;

import com.ishland.c2me.opts.worldgen.kernels.lattice.PerlinLattice;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.generator.NoiseFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.ClampFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.LerpFunction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = LerpFunction.Sampler.class, remap = false)
public abstract class MixinBlendLimits {
    @Shadow @Final private DensitySampler alpha;
    @Shadow @Final private DensitySampler first;
    @Shadow @Final private DensitySampler second;

    @Unique
    private static final String SAMPLE = "Lnet/minecraft/world/level/levelgen/densityfunction/DensitySampler;sampleVolume("
            + "Lnet/minecraft/world/level/levelgen/densityfunction/SamplerContext;"
            + "Lnet/minecraft/world/level/levelgen/densityfunction/DensityBuffer;"
            + "Lnet/minecraft/world/level/levelgen/densityfunction/DensityVolume;)V";

    @WrapOperation(method = "sampleVolume", at = {
            @At(value = "INVOKE", target = SAMPLE, ordinal = 1),
            @At(value = "INVOKE", target = SAMPLE, ordinal = 2)
    }, require = 2)
    private void c2me$selectLimits(DensitySampler operand, SamplerContext context, DensityBuffer dst, DensityVolume volume,
                                    Operation<Void> original, @Local(argsOnly = true) DensityBuffer weights) {
        if (first != second && (operand == first || operand == second)
                && alpha instanceof ClampFunction.Sampler clamp && clamp.min() == 0 && clamp.max() == 1
                && first instanceof NoiseFunction.Sampler low && second instanceof NoiseFunction.Sampler high
                && PerlinLattice.canMask(context, weights, dst, volume, low, high)) {
            PerlinLattice scratch = PerlinLattice.scratch();
            if (scratch.beginLimit(weights, dst, volume, operand == first ? 1.0f : 0.0f)) {
                try {
                    original.call(operand, context, dst, volume);
                } finally {
                    scratch.endLimit();
                }
                return;
            }
        }
        original.call(operand, context, dst, volume);
    }
}
