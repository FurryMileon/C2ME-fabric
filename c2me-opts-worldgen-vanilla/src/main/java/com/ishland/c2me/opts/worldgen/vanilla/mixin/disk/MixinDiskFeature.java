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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.disk;

import com.ishland.c2me.opts.worldgen.vanilla.common.disk.DiskCandidates;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.blockpredicate.BlockPredicate;
import net.minecraft.world.gen.feature.DiskFeature;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = DiskFeature.class, priority = 1000)
public abstract class MixinDiskFeature {
    @Shadow @Final private BlockPredicate target;
    @Shadow @Final private int halfHeight;

    @WrapOperation(method = "generate", at = @At(value = "INVOKE", ordinal = 0, target =
            "Lnet/minecraft/util/math/BlockPos;iterate(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/util/math/BlockPos;)Ljava/lang/Iterable;"),
            require = 0, expect = 0)
    private Iterable<BlockPos> c2me$diskColumns(BlockPos min, BlockPos max, Operation<Iterable<BlockPos>> original,
                                              @Local(argsOnly = true) StructureWorldAccess level,
                                              @Local(argsOnly = true) BlockPos center) {
        // Vanilla already sampled the radius. It still owns the original per-column predicate,
        // result provider, writes, return value and marking above each run of placements.
        var candidates = DiskCandidates.create(level, center, min, max, target, halfHeight);
        return candidates == null ? original.call(min, max) : candidates;
    }
}
