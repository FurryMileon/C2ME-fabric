// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.climate.mixin;

import com.ishland.c2me.opts.worldgen.kernels.climate.ClimateTreeAccess;
import com.llamalad7.mixinextras.expression.Definition;
import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

@Mixin(value = Climate.ParameterList.class, remap = false)
public abstract class MixinClimateParameterList {
    // Applied last so this modifier sits directly after the method reference, before any
    // other expression-value modifiers can replace it with a custom objective.
    @Definition(id = "distance", method = "Lnet/minecraft/world/level/biome/Climate$RTree$Node;distance([J)J", remap = false)
    @Expression("::distance")
    @ModifyExpressionValue(method = "findValueIndex(Lnet/minecraft/world/level/biome/Climate$TargetPoint;)Ljava/lang/Object;",
            at = @At("MIXINEXTRAS:EXPRESSION"), order = Integer.MAX_VALUE, remap = false, require = 1)
    @Coerce
    private Object c2me$markDefaultMetric(@Coerce Object metric) {
        // The two-argument overload remains virtual. A subclass sees the original metric.
        return ((Object) this).getClass() == Climate.ParameterList.class ? ClimateTreeAccess.DEFAULT_METRIC : metric;
    }
}
