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

package com.ishland.c2me.opts.worldgen.general.mixin.fiddle;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.common.fiddle.NeighborBiomes;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.util.collection.BoundedRegionArray;
import net.minecraft.world.biome.source.BiomeSupplier;
import net.minecraft.world.chunk.ChunkGenerating;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ChunkGenerating.class)
public class MixinChunkGenerating {
    // A foreign hook may change what the lookup returns, which reading the chunks directly would skip.
    @Unique private static volatile Boolean c2me$plain;

    @ModifyReturnValue(method = "getBiomeSupplierFromChunks", at = @At("RETURN"), require = 0, expect = 0)
    private static BiomeSupplier c2me$exposeNeighbors(BiomeSupplier lookup,
                                                     @Local(ordinal = 1) BoundedRegionArray<BiomeSupplier> chunks) {
        Boolean plain = c2me$plain;
        if (plain == null) c2me$plain = plain = WorldgenMixins.unmodified(ChunkGenerating.class, "getBiomeSupplierFromChunks");
        return plain ? new NeighborBiomes(lookup, chunks) : lookup;
    }
}
