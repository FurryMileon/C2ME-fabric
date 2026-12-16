// SPDX-License-Identifier: LGPL-3.0-only

package com.ishland.c2me.opts.worldgen.kernels.surface.mixin;

import com.ishland.c2me.opts.worldgen.kernels.surface.ScalarSurfaceTests;
import com.ishland.c2me.opts.worldgen.kernels.surface.SurfaceProgram;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.condition.ConditionEvaluator;
import net.minecraft.world.level.levelgen.material.condition.WaterCondition;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = WaterCondition.class, remap = false)
public abstract class MixinWaterCondition {
    @Shadow @Final private int offset;
    @Shadow @Final private int surfaceDepthMultiplier;
    @Shadow @Final private boolean addStoneDepth;

    @ModifyReturnValue(method = "compile", at = @At("RETURN"))
    private ConditionEvaluator c2me$directWaterTest(ConditionEvaluator compiled, MaterialRuleContext context) {
        if (this.surfaceDepthMultiplier != 0 || compiled == null
                || !SurfaceProgram.unmodified(WaterCondition.class) || !SurfaceProgram.unmodified(compiled.getClass())
                || !compiled.getClass().getName().equals("net.minecraft.world.level.levelgen.material.condition.WaterCondition$1")) {
            return compiled;
        }
        return ScalarSurfaceTests.waterHeight(context, this.offset, this.addStoneDepth);
    }
}
