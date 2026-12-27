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
import net.minecraft.world.gen.surfacebuilder.BooleanSupplier;
import net.minecraft.world.gen.surfacebuilder.MaterialRuleContext;
import net.minecraft.world.gen.surfacebuilder.WaterMaterialCondition;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = WaterMaterialCondition.class, priority = 1000)
public abstract class MixinWaterCondition {
    @Shadow @Final private int offset;
    @Shadow @Final private int surfaceDepthMultiplier;
    @Shadow @Final private boolean addStoneDepth;

    @ModifyReturnValue(method = "getPredicate", at = @At("RETURN"))
    private BooleanSupplier c2me$directWaterTest(BooleanSupplier compiled, MaterialRuleContext context) {
        if (!ScalarSurfaceTests.WaterHeight.PLAIN || compiled == null
                || !SurfaceRuleProgram.unmodified(WaterMaterialCondition.class) || !SurfaceRuleProgram.unmodified(compiled.getClass())
                || !compiled.getClass().getName().equals(WaterMaterialCondition.class.getName() + "$1")) {
            return compiled;
        }
        return new ScalarSurfaceTests.WaterHeight(context, this.offset, this.surfaceDepthMultiplier, this.addStoneDepth);
    }
}
