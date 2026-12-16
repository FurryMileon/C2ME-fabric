// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.surface.mixin;

import com.ishland.c2me.opts.worldgen.kernels.surface.OreWitness;
import com.ishland.c2me.opts.worldgen.kernels.surface.SurfaceProgram;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.MaterialRules;
import net.minecraft.world.level.levelgen.material.rule.OreVeinRule;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value=OreVeinRule.class,remap=false)
public abstract class MixinOreVeinRule {
    @ModifyReturnValue(method = "compile", at = @At("RETURN"), require = 0)
    private RuleEvaluator c2me$attachProof(RuleEvaluator original, MaterialRuleContext context,
                                            @Local(index=2) MaterialRules.DensityGetter density) {
        if (!(density instanceof OreWitness.Grid grid) || !SurfaceProgram.isVanillaClosure(original, OreVeinRule.class)) {
            return original;
        }
        return OreWitness.link(context, grid, original);
    }
}
