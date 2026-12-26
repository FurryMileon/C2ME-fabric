/*
 * SPDX-License-Identifier: LGPL-3.0-only
 *
 * This file is a part of Concurrent Chunk Management Engine,
 * a mod designed to improve the chunk performance of Minecraft.
 *
 * Copyright (c) 2021-2026 ishland
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation, version 3 only.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.ishland.c2me.opts.worldgen.vanilla.mixin.surface;

import com.ishland.c2me.opts.worldgen.vanilla.common.surface.SurfaceRuleProgram;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.gen.surfacebuilder.BlockStateRule;
import net.minecraft.world.gen.surfacebuilder.BooleanSupplier;
import net.minecraft.world.gen.surfacebuilder.ConditionMaterialRule;
import net.minecraft.world.gen.surfacebuilder.MaterialRule;
import net.minecraft.world.gen.surfacebuilder.MaterialRuleContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = ConditionMaterialRule.class, priority = 1000)
public abstract class MixinConditionRule {
    @WrapOperation(method = "getBlockStateRule", require = 0, expect = 0, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/gen/surfacebuilder/MaterialRule;getBlockStateRule(Lnet/minecraft/world/gen/surfacebuilder/MaterialRuleContext;)Lnet/minecraft/world/gen/surfacebuilder/BlockStateRule;"))
    private BlockStateRule c2me$compileInactiveFollowup(MaterialRule followup, MaterialRuleContext context,
                                                    Operation<BlockStateRule> original,
                                                    @Local(index = 2) BooleanSupplier test) {
        if (test == SurfaceRuleProgram.ConstantTest.NEVER && SurfaceRuleProgram.unmodified(ConditionMaterialRule.class)) {
            return SurfaceRuleProgram.compileInactive(followup, context);
        }
        return original.call(followup, context);
    }

    @ModifyReturnValue(method = "getBlockStateRule", at = @At("RETURN"))
    private BlockStateRule c2me$compileGuard(BlockStateRule compiled,
                                          @Local(index = 2) BooleanSupplier test,
                                          @Local(index = 3) BlockStateRule followup) {
        if (!SurfaceRuleProgram.isVanillaClosure(compiled, ConditionMaterialRule.class) || test == null || followup == null) return compiled;
        return SurfaceRuleProgram.conditional(test, followup);
    }
}
