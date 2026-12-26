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

package com.ishland.c2me.opts.worldgen.general.common.fiddle;

import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.collection.BoundedRegionArray;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.BiomeSupplier;

/** The vanilla 3x3 chunk lookup used for upscaling, with its per-chunk sources still reachable. */
public record NeighborBiomes(BiomeSupplier lookup, BoundedRegionArray<BiomeSupplier> chunks) implements BiomeSupplier {
    @Override
    public RegistryEntry<Biome> getBiomeForNoiseGen(int x, int y, int z) {
        return this.lookup.getBiomeForNoiseGen(x, y, z);
    }
}
