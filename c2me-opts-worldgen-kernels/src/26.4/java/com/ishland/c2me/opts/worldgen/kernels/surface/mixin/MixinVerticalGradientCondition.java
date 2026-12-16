// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.surface.mixin;

import com.ishland.c2me.opts.worldgen.kernels.surface.ScalarSurfaceTests;
import com.ishland.c2me.opts.worldgen.kernels.surface.SurfaceProgram;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.condition.ConditionEvaluator;
import net.minecraft.world.level.levelgen.material.condition.VerticalGradientCondition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = VerticalGradientCondition.class, remap = false)
public abstract class MixinVerticalGradientCondition {
    @ModifyReturnValue(method = "compile", at = @At("RETURN"), require = 0)
    private ConditionEvaluator c2me$splitGradient(ConditionEvaluator original, MaterialRuleContext context,
                                                @Local(index = 2) int floor, @Local(index = 3) int ceiling) {
        if (original == null || !original.getClass().getName().equals(VerticalGradientCondition.class.getName() + "$1")
                || !SurfaceProgram.unmodified(VerticalGradientCondition.class)
                || !SurfaceProgram.unmodified(original.getClass())
                || !SurfaceProgram.unmodified(MaterialRuleContext.LazyYCondition.class)) return original;
        return new ScalarSurfaceTests.VerticalBand(context, floor, ceiling, original);
    }
}
