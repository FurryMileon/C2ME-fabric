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

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.vanilla.common.lichen.GrowthRetries;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.util.Util;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.feature.MultifaceGrowthFeature;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(value = MultifaceGrowthFeature.class, priority = 1000)
public abstract class MixinMultifaceGrowthFeature {
    @Shadow @Final private Block placeBlock;
    @Shadow @Final private RegistryEntryList<Block> canBePlacedOn;
    @Shadow protected abstract ObjectArrayList<Direction> getValidFacingDirections();

    @Unique
    private static final boolean c2me$plainShuffle = WorldgenMixins.unmodified(MultifaceGrowthFeature.class, Direction.Type.class)
            & WorldgenMixins.unmodified(Util.class, "copyShuffled", "shuffle");

    // Vanilla builds a fresh list for every call. Remove the excluded face in
    // encounter order, then run the same shuffle on that list instead of a copy.
    @Inject(method = "getShuffledFacingDirections(Lnet/minecraft/util/math/random/Random;Lnet/minecraft/util/math/Direction;)Ljava/util/List;",
            at = @At("HEAD"), cancellable = true, require = 0, expect = 0)
    private void c2me$shuffleExcept(Random random, Direction excluded, CallbackInfoReturnable<List<Direction>> cir) {
        if (!c2me$plainShuffle) return;
        var directions = getValidFacingDirections();
        directions.remove(excluded);
        Util.shuffle(directions, random);
        cir.setReturnValue(directions);
    }

    @ModifyExpressionValue(method = "generate(Lnet/minecraft/world/StructureWorldAccess;Lnet/minecraft/world/gen/chunk/ChunkGenerator;Lnet/minecraft/util/math/random/Random;Lnet/minecraft/util/math/BlockPos;)Z", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lnet/minecraft/world/gen/feature/MultifaceGrowthFeature;searchRange:I"), require = 0, expect = 0, allow = 1)
    private int c2me$stopHopelessRetries(int limit, @Local(index = 11) int attempt,
                                         @Local(index = 9) Direction search,
                                         @Local(index = 10) List<Direction> directions,
                                         @Local(argsOnly = true) StructureWorldAccess level, @Local(argsOnly = true) BlockPos origin) {
        // Only shorten a retry: each attempt from this direction uses the same position.
        if (attempt != 1 || limit != 20 || placeBlock != Blocks.GLOW_LICHEN
                || !(canBePlacedOn instanceof RegistryEntryList.Direct<Block> supports)) return limit;
        return GrowthRetries.canSkip(level, origin, search, directions, supports) ? attempt : limit;
    }
}
