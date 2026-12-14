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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.material;

import com.ishland.c2me.opts.worldgen.vanilla.common.SurfaceRules;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.gen.surfacebuilder.BiomeMaterialCondition;
import net.minecraft.world.gen.surfacebuilder.BooleanSupplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BiomeMaterialCondition.class)
public class MixinBiomeMaterialCondition {
    // The two early returns are disjoint and superset, respectively. The last
    // return is a live per-position predicate, which must never be folded.
    @ModifyReturnValue(method = "getPredicate", at = @At(value = "RETURN", ordinal = 0))
    private BooleanSupplier disjoint(BooleanSupplier original) {
        return SurfaceRules.NEVER;
    }

    @ModifyReturnValue(method = "getPredicate", at = @At(value = "RETURN", ordinal = 1))
    private BooleanSupplier superset(BooleanSupplier original) {
        return SurfaceRules.ALWAYS;
    }
}
