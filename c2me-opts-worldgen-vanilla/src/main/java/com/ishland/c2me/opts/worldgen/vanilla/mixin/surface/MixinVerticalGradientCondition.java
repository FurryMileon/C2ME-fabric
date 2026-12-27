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

import com.ishland.c2me.opts.worldgen.vanilla.common.surface.ScalarSurfaceTests;
import com.ishland.c2me.opts.worldgen.vanilla.common.surface.SurfaceRuleProgram;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.util.math.random.RandomSplitter;
import net.minecraft.world.gen.surfacebuilder.BooleanSupplier;
import net.minecraft.world.gen.surfacebuilder.MaterialRuleContext;
import net.minecraft.world.gen.surfacebuilder.VerticalGradientMaterialCondition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = VerticalGradientMaterialCondition.class, priority = 1000)
public abstract class MixinVerticalGradientCondition {
    @ModifyReturnValue(method = "getPredicate", at = @At("RETURN"), require = 0, expect = 0)
    private BooleanSupplier c2me$splitGradient(BooleanSupplier original, MaterialRuleContext context,
                                                @Local(index = 2) int floor, @Local(index = 3) int ceiling,
                                                @Local(index = 4) RandomSplitter splitter) {
        if (original == null || !original.getClass().getName().equals(VerticalGradientMaterialCondition.class.getName() + "$1")
                || !SurfaceRuleProgram.unmodified(VerticalGradientMaterialCondition.class)
                || !SurfaceRuleProgram.unmodified(original.getClass())
                || !SurfaceRuleProgram.unmodified(MaterialRuleContext.FullLazyAbstractPredicate.class)) return original;
        return ScalarSurfaceTests.VerticalBand.create(context, floor, ceiling, splitter, original);
    }
}
