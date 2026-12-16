// SPDX-License-Identifier: LGPL-3.0-only

package com.ishland.c2me.opts.worldgen.kernels.surface.mixin;

import com.ishland.c2me.opts.worldgen.kernels.surface.SurfaceProgram;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.level.levelgen.material.condition.BiomeCondition;
import net.minecraft.world.level.levelgen.material.condition.ConditionEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = BiomeCondition.class, remap = false)
public abstract class MixinBiomeCondition {
    @ModifyReturnValue(method = "compile", at = @At("RETURN"))
    private ConditionEvaluator c2me$markConstant(ConditionEvaluator compiled) {
        // The only lambdas returned by this compile method are () -> false and () -> true.
        // The runtime biome lookup is an anonymous class, and foreign evaluators are opaque.
        if (!SurfaceProgram.isVanillaClosure(compiled, BiomeCondition.class)) return compiled;
        return compiled.test() ? SurfaceProgram.ConstantTest.ALWAYS : SurfaceProgram.ConstantTest.NEVER;
    }
}
