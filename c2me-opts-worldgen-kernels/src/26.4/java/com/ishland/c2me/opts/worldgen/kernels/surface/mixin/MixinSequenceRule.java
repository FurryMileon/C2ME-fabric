// SPDX-License-Identifier: LGPL-3.0-only

package com.ishland.c2me.opts.worldgen.kernels.surface.mixin;

import com.ishland.c2me.opts.worldgen.kernels.surface.SurfaceProgram;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import net.minecraft.world.level.levelgen.material.rule.SequenceRule;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = SequenceRule.class, remap = false)
public abstract class MixinSequenceRule {
    @ModifyReturnValue(method = "compile", at = @At("TAIL"))
    private RuleEvaluator c2me$compileSequence(RuleEvaluator compiled, @Local(index = 2) RuleEvaluator[] children) {
        if (!SurfaceProgram.isVanillaClosure(compiled, SequenceRule.class)) return compiled;
        return SurfaceProgram.sequence(children, compiled);
    }
}
