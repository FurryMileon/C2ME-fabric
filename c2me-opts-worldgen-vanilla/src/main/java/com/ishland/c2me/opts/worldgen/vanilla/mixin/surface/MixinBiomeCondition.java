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
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.gen.surfacebuilder.BiomeMaterialCondition;
import net.minecraft.world.gen.surfacebuilder.BooleanSupplier;
import net.minecraft.world.gen.surfacebuilder.MaterialRuleContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = BiomeMaterialCondition.class, priority = 1000)
public abstract class MixinBiomeCondition {
    @Shadow @Final private RegistryEntryList<Biome> biomes;

    @ModifyReturnValue(method = "getPredicate", at = @At("RETURN"))
    private BooleanSupplier c2me$compileBiomeTest(BooleanSupplier compiled, MaterialRuleContext context) {
        // The only lambdas returned by this compile method are () -> false and () -> true.
        if (SurfaceRuleProgram.isVanillaClosure(compiled, BiomeMaterialCondition.class)) {
            return compiled.get() ? SurfaceRuleProgram.ConstantTest.ALWAYS : SurfaceRuleProgram.ConstantTest.NEVER;
        }
        // Keep tags and foreign predicates opaque.
        if (compiled != null && biomes instanceof RegistryEntryList.Direct<Biome> direct
                && ScalarSurfaceTests.DirectBiome.SUPPORTED && SurfaceRuleProgram.unmodified(BiomeMaterialCondition.class)
                && compiled.getClass().getName().equals(BiomeMaterialCondition.class.getName() + "$1")
                && SurfaceRuleProgram.unmodified(compiled.getClass())) {
            return new ScalarSurfaceTests.DirectBiome(context, direct);
        }
        return compiled;
    }
}
