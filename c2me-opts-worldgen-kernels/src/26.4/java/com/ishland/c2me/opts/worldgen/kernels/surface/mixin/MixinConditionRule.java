// SPDX-License-Identifier: LGPL-3.0-only

package com.ishland.c2me.opts.worldgen.kernels.surface.mixin;

import com.ishland.c2me.opts.worldgen.kernels.surface.SurfaceProgram;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.condition.ConditionEvaluator;
import net.minecraft.world.level.levelgen.material.rule.ConditionRule;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = ConditionRule.class, remap = false)
public abstract class MixinConditionRule {
    @WrapOperation(method = "compile", require = 0, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/levelgen/material/rule/MaterialRule;compile(Lnet/minecraft/world/level/levelgen/material/MaterialRuleContext;)Lnet/minecraft/world/level/levelgen/material/rule/RuleEvaluator;"))
    private RuleEvaluator c2me$compileInactiveFollowup(MaterialRule followup, MaterialRuleContext context,
                                                    Operation<RuleEvaluator> original,
                                                    @Local(index = 2) ConditionEvaluator test) {
        if (test == SurfaceProgram.ConstantTest.NEVER && SurfaceProgram.unmodified(ConditionRule.class)) {
            return SurfaceProgram.compileInactive(followup, context);
        }
        return original.call(followup, context);
    }

    @ModifyReturnValue(method = "compile", at = @At("RETURN"))
    private RuleEvaluator c2me$compileGuard(RuleEvaluator compiled,
                                          @Local(index = 2) ConditionEvaluator test,
                                          @Local(index = 3) RuleEvaluator followup) {
        if (!SurfaceProgram.isVanillaClosure(compiled, ConditionRule.class) || test == null || followup == null) return compiled;
        return SurfaceProgram.conditional(test, followup);
    }
}
