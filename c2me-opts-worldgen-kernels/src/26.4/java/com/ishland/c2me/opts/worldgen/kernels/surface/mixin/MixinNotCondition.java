// SPDX-License-Identifier: LGPL-3.0-only

package com.ishland.c2me.opts.worldgen.kernels.surface.mixin;

import com.ishland.c2me.opts.worldgen.kernels.surface.SurfaceProgram;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.levelgen.material.condition.ConditionEvaluator;
import net.minecraft.world.level.levelgen.material.condition.NotCondition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = NotCondition.class, remap = false)
public abstract class MixinNotCondition {
    @ModifyReturnValue(method = "compile", at = @At("RETURN"))
    private ConditionEvaluator c2me$foldConstant(ConditionEvaluator compiled, @Local(index = 2) ConditionEvaluator target) {
        if (!(target instanceof SurfaceProgram.ConstantTest constant)
                || !SurfaceProgram.isVanillaClosure(compiled, NotCondition.class)) return compiled;
        return constant == SurfaceProgram.ConstantTest.ALWAYS
                ? SurfaceProgram.ConstantTest.NEVER : SurfaceProgram.ConstantTest.ALWAYS;
    }
}
