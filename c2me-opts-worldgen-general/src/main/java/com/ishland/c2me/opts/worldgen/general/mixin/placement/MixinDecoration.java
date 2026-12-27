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

package com.ishland.c2me.opts.worldgen.general.mixin.placement;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.common.placement.SimplePlacement;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.feature.FeaturePlacer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = ChunkGenerator.class, priority = 1000)
public abstract class MixinDecoration {
    @Unique private static final boolean c2me$ownsPlacer = WorldgenMixins.unmodified(ChunkGenerator.class, "generateFeatures")
            & WorldgenMixins.unmodified(FeaturePlacer.class);

    // This local never escapes and a failed placement aborts decoration. Externally supplied placers
    // must retain vanilla's pending stack on exceptions and when a callback re-enters the same placer.
    @ModifyExpressionValue(method = "generateFeatures", at = @At(value = "NEW", target = "net/minecraft/world/gen/feature/FeaturePlacer"),
            require = 0, expect = 0, allow = 1)
    private FeaturePlacer c2me$ownPlacer(FeaturePlacer placer) {
        if (c2me$ownsPlacer && placer.getClass() == FeaturePlacer.class && placer instanceof SimplePlacement.Owner owner) {
            owner.c2me$setDecoration(new SimplePlacement());
        }
        return placer;
    }
}
