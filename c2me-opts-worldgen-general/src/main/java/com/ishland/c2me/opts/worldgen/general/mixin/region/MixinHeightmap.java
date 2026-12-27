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

package com.ishland.c2me.opts.worldgen.general.mixin.region;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.common.region.HeightmapPopulation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.BlockState;
import net.minecraft.world.Heightmap;
import net.minecraft.world.chunk.Chunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;
import java.util.function.Predicate;

@Mixin(Heightmap.class)
public class MixinHeightmap {
    @Unique private static final boolean c2me$plainPredicates = WorldgenMixins.unmodified(Heightmap.class, "trackUpdate")
            & WorldgenMixins.unmodified(Heightmap.Type.class, "getBlockPredicate");

    // The first test in trackUpdate sees four different predicates in a tight loop. Give each a
    // constant receiver, but call the very same predicate on every update (including after tag reloads).
    @WrapOperation(method = "trackUpdate", at = @At(value = "INVOKE", ordinal = 0,
            target = "Ljava/util/function/Predicate;test(Ljava/lang/Object;)Z"), require = 0, expect = 0, allow = 1)
    private boolean c2me$testHeight(Predicate<BlockState> predicate, Object value, Operation<Boolean> original) {
        if (c2me$plainPredicates && value instanceof BlockState state) {
            var surface = Heightmap.Type.WORLD_SURFACE.getBlockPredicate();
            if (predicate == surface) return surface.test(state);
            var floor = Heightmap.Type.OCEAN_FLOOR.getBlockPredicate();
            if (predicate == floor) return floor.test(state);
            var motion = Heightmap.Type.MOTION_BLOCKING.getBlockPredicate();
            if (predicate == motion) return motion.test(state);
            var noLeaves = Heightmap.Type.MOTION_BLOCKING_NO_LEAVES.getBlockPredicate();
            if (predicate == noLeaves) return noLeaves.test(state);
        }
        return original.call(predicate, value);
    }

    @Inject(method = "populateHeightmaps", at = @At("HEAD"), cancellable = true)
    private static void c2me$populateBySection(Chunk chunk, Set<Heightmap.Type> types, CallbackInfo ci) {
        if (!types.isEmpty() && HeightmapPopulation.populate(chunk, types)) ci.cancel();
    }
}
