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

package com.ishland.c2me.opts.worldgen.vanilla.common.ore;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.Heightmap;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ProtoChunk;

/** Skips the ore rectangle scan for heightmaps whose peak is below the requested Y. */
public final class OreHeights {
    // The peak is valid only if all heightmap writes invalidate it.
    public static final boolean PLAIN = WorldgenMixins.unmodified(ChunkRegion.class, "containsYRangeInArea", "getChunk")
            & WorldgenMixins.unmodified(Heightmap.class)
            & WorldgenMixins.unmodified(Chunk.class, "getOrPopulateHeightmap", "getHeightmap", "sampleHeightmap")
            & WorldgenMixins.unmodified(ProtoChunk.class, "getOrPopulateHeightmap", "getHeightmap", "sampleHeightmap");

    private OreHeights() {}

    /** Checks the lower height bound within a rectangle inside the write zone. */
    public static boolean anyAtOrAbove(ChunkRegion world, Heightmap.Type type, int minX, int minZ,
                                       int maxX, int maxZ, int minY) {
        for (int chunkZ = minZ >> 4; chunkZ <= maxZ >> 4; chunkZ++) {
            for (int chunkX = minX >> 4; chunkX <= maxX >> 4; chunkX++) {
                // Request each heightmap before skipping its columns so priming order is unchanged.
                Heightmap map = world.getChunk(chunkX, chunkZ).getOrPopulateHeightmap(type);
                if (((HeightmapPeak) map).c2me$highestColumn() < minY) continue;
                for (int x = Math.max(minX, chunkX << 4), lastX = Math.min(maxX, (chunkX << 4) + 15); x <= lastX; x++) {
                    for (int z = Math.max(minZ, chunkZ << 4), lastZ = Math.min(maxZ, (chunkZ << 4) + 15); z <= lastZ; z++) {
                        if (map.get(x & 15, z & 15) >= minY) return true;
                    }
                }
            }
        }
        return false;
    }
}
