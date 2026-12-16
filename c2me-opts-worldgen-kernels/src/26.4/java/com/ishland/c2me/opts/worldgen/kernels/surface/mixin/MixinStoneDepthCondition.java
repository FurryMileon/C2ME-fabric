// SPDX-License-Identifier: LGPL-3.0-only

package com.ishland.c2me.opts.worldgen.kernels.surface.mixin;

import com.ishland.c2me.opts.worldgen.kernels.surface.ScalarSurfaceTests;
import com.ishland.c2me.opts.worldgen.kernels.surface.SurfaceProgram;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.condition.ConditionEvaluator;
import net.minecraft.world.level.levelgen.material.condition.StoneDepthCondition;
import net.minecraft.world.level.levelgen.placement.CaveSurface;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = StoneDepthCondition.class, remap = false)
public abstract class MixinStoneDepthCondition {
    @Shadow @Final private int offset;
    @Shadow @Final private boolean addSurfaceDepth;
    @Shadow @Final private int secondaryDepthRange;
    @Shadow @Final private CaveSurface surfaceType;

    @ModifyReturnValue(method = "compile", at = @At("RETURN"))
    private ConditionEvaluator c2me$directDepthTest(ConditionEvaluator compiled, MaterialRuleContext context) {
        if (this.addSurfaceDepth || this.secondaryDepthRange != 0 || compiled == null
                || !SurfaceProgram.unmodified(StoneDepthCondition.class) || !SurfaceProgram.unmodified(compiled.getClass())
                || !compiled.getClass().getName().equals("net.minecraft.world.level.levelgen.material.condition.StoneDepthCondition$1")) {
            return compiled;
        }
        return ScalarSurfaceTests.stoneDepth(context, 1 + this.offset, this.surfaceType == CaveSurface.CEILING);
    }
}
