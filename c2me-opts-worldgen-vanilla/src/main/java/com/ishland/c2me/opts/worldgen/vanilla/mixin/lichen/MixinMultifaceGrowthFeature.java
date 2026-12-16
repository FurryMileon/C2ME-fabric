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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.lichen;

import com.ishland.c2me.opts.worldgen.vanilla.common.lichen.LichenSearch;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.feature.MultifaceGrowthFeature;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(value = MultifaceGrowthFeature.class, priority = 1000)
public abstract class MixinMultifaceGrowthFeature {
    @Shadow @Final private Block placeBlock;
    @Shadow @Final private RegistryEntryList<Block> canBePlacedOn;

    @ModifyExpressionValue(method = "generate(Lnet/minecraft/world/StructureWorldAccess;Lnet/minecraft/world/gen/chunk/ChunkGenerator;Lnet/minecraft/util/math/random/Random;Lnet/minecraft/util/math/BlockPos;)Z", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lnet/minecraft/world/gen/feature/MultifaceGrowthFeature;searchRange:I"), require = 0, allow = 1)
    private int c2me$skipLichenRetries(int limit, @Local(index = 11) int attempt,
                                     @Local(index = 9) Direction search,
                                     @Local(index = 10) List<Direction> directions,
                                     @Local(argsOnly = true) StructureWorldAccess level, @Local(argsOnly = true) BlockPos origin) {
        // In 26.4 the inner loop always sets pos to origin + searchDirection.
        // Leave the first attempt and the preceding per-direction shuffle alone.
        if (attempt != 1 || limit != 20 || placeBlock != Blocks.GLOW_LICHEN
                || !(canBePlacedOn instanceof RegistryEntryList.Direct<Block> supports)) return limit;
        return LichenSearch.canSkip(level, origin, search, directions, supports) ? attempt : limit;
    }
}
