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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.dungeon;

import com.ishland.c2me.opts.worldgen.vanilla.common.dungeon.DungeonValidation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.feature.DungeonFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = DungeonFeature.class, priority = 1000)
public abstract class MixinDungeonFeature {
    // First store of dx: both size draws and all bounds are set, but the
    // validation loop has not made any reads. Placement initializes its own dx.
    @ModifyVariable(method = "generate", at = @At(value = "STORE", ordinal = 0), index = 16, require = 0, expect = 0, allow = 1)
    private int c2me$validateRoom(int dx, StructureWorldAccess level, ChunkGenerator generator, Random random,
                                  BlockPos origin, @Local(index = 9) int maxX, @Local(index = 13) int minZ,
                                  @Local(index = 14) int maxZ, @Local(index = 15) LocalIntRef holeCount) {
        int openings = DungeonValidation.openings(level, origin, dx, maxX, minZ, maxZ);
        if (openings < 0) return dx;
        holeCount.set(openings);
        // Skip the first loop only; use the game's existing acceptance branch.
        return maxX + 1;
    }
}
