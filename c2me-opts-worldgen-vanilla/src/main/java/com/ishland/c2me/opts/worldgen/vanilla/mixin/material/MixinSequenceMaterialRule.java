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
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.gen.surfacebuilder.BlockStateRule;
import net.minecraft.world.gen.surfacebuilder.SequenceMaterialRule;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SequenceMaterialRule.class)
public class MixinSequenceMaterialRule {
    @ModifyReturnValue(method = "getBlockStateRule", at = @At(value = "RETURN", ordinal = 1))
    private BlockStateRule compactSequence(BlockStateRule original, @Local BlockStateRule[] rules) {
        int live = 0;
        for (BlockStateRule rule : rules) if (rule != SurfaceRules.MISS) rules[live++] = rule;
        if (live == 0) return SurfaceRules.MISS;
        if (live == 1) return rules[0];
        if (live == rules.length) return original;
        final int count = live;
        return (x, y, z) -> {
            for (int i = 0; i < count; i++) {
                var state = rules[i].tryApply(x, y, z);
                if (state != null) return state;
            }
            return null;
        };
    }
}
