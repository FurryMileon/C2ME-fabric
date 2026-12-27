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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.geode;

import com.ishland.c2me.opts.worldgen.vanilla.common.geode.GeodeNoiseGrid;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.mojang.datafixers.util.Pair;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.noise.NoiseSampler;
import net.minecraft.world.gen.feature.GeodeFeature;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(value = GeodeFeature.class, priority = 1000)
public abstract class MixinGeodeFeature {
    @Shadow @Final private double noiseMultiplier;

    @WrapOperation(method = "generate", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/util/math/BlockPos;iterate(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/util/math/BlockPos;)Ljava/lang/Iterable;"),
            require = 1, allow = 1)
    private Iterable<BlockPos> c2me$batchGeodeNoise(BlockPos min, BlockPos max, Operation<Iterable<BlockPos>> original,
                                                   @Local LocalRef<NoiseSampler> noise,
                                                   @Local(ordinal = 0) List<Pair<BlockPos, Integer>> points,
                                                   @Local(ordinal = 4) double outerCrust) {
        GeodeNoiseGrid grid = GeodeNoiseGrid.prepare(noise.get(), min, max);
        if (grid != null) {
            noise.set(grid);
            if (max.getClass() == BlockPos.class) min = grid.firstCandidate(min, points, noiseMultiplier, outerCrust);
        }
        return original.call(min, max);
    }

    @ModifyReturnValue(method = "generate", at = @At("RETURN"), require = 2, allow = 2)
    private boolean c2me$releaseGeodeNoise(boolean placed, @Local NoiseSampler noise) {
        if (noise instanceof GeodeNoiseGrid grid) grid.release();
        return placed;
    }
}
