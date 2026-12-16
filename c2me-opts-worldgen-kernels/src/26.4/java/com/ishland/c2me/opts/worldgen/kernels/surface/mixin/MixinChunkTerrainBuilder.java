// SPDX-License-Identifier: LGPL-3.0-only

package com.ishland.c2me.opts.worldgen.kernels.surface.mixin;

import com.ishland.c2me.opts.worldgen.kernels.surface.SurfaceProgram;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.level.levelgen.ChunkTerrainBuilder;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = ChunkTerrainBuilder.class, remap = false)
public abstract class MixinChunkTerrainBuilder {
    @ModifyExpressionValue(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/material/rule/MaterialRule;compile(Lnet/minecraft/world/level/levelgen/material/MaterialRuleContext;)Lnet/minecraft/world/level/levelgen/material/rule/RuleEvaluator;"))
    private RuleEvaluator c2me$linkSurfaceProgram(RuleEvaluator compiled) {
        return SurfaceProgram.link(compiled);
    }
}
