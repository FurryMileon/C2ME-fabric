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

package com.ishland.c2me.opts.worldgen.vanilla.common.dungeon;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.common.region.FeatureReads;
import com.ishland.c2me.opts.worldgen.general.common.region.RegionView;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.dimension.DimensionType;
import net.minecraft.world.gen.feature.DungeonFeature;

public final class DungeonValidation {
    private static final boolean PLAIN = FeatureReads.PLAIN && WorldgenMixins.unmodified(DungeonFeature.class, "generate");

    private DungeonValidation() {}

    /** Negative leaves validation to vanilla. Zero also encodes a broken floor or ceiling. */
    public static int openings(StructureWorldAccess level, BlockPos origin, int minX, int maxX, int minZ, int maxZ) {
        if (!PLAIN || !(level instanceof ChunkRegion region) || region.getClass() != ChunkRegion.class
                || !(level instanceof RegionView view) || origin == null || origin.getClass() != BlockPos.class
                || maxX < 3 || maxX > 4 || maxZ < 3 || maxZ > 4 || minX != -maxX || minZ != -maxZ) return -1;

        int x = origin.getX(), y = origin.getY(), z = origin.getZ();
        int west = x + minX, east = x + maxX, north = z + minZ, south = z + maxZ;
        int floor = y - 1, ceiling = y + 4;
        DimensionType dimension = region.getDimension();
        if (west > east || north > south || floor > ceiling || floor < dimension.minY()
                || ceiling >= dimension.minY() + dimension.height()) return -1;

        // The entire footprint must be readable without diagnostics, even if the
        // shortcut wouldn't visit it. Never speculate with getChunk on a cache miss.
        BlockPos.Mutable cursor = new BlockPos.Mutable();
        for (int cx = west >> 4; cx <= east >> 4; ++cx) {
            for (int cz = north >> 4; cz <= south >> 4; ++cz) {
                if (!region.isWithinSafeArea(cursor.set(cx << 4, y, cz << 4))) return -1;
                var chunk = view.c2me$featureChunk(cx, cz);
                if (chunk == null || !FeatureReads.plainSection(chunk.getSection(chunk.getSectionIndex(floor)))) return -1;
                if ((floor >> 4) != (ceiling >> 4)
                        && !FeatureReads.plainSection(chunk.getSection(chunk.getSectionIndex(ceiling)))) return -1;
            }
        }

        if (!solidPair(region, cursor, west, floor, ceiling, north)) return 0;

        int openings = 0;
        for (int dx = minX; dx <= maxX; ++dx) {
            // Side columns include their corners; the two end points of each
            // interior X column complete the perimeter without revisiting them.
            int stepZ = dx == minX || dx == maxX ? 1 : maxZ - minZ;
            for (int dz = minZ; dz <= maxZ; dz += stepZ) {
                if (region.isAir(cursor.set(x + dx, y, z + dz))
                        && region.isAir(cursor.set(x + dx, y + 1, z + dz))
                        && ++openings == 6) return openings;
            }
        }
        if (openings == 0) return 0;

        for (int dx = minX; dx <= maxX; ++dx) {
            for (int dz = dx == minX ? minZ + 1 : minZ; dz <= maxZ; ++dz) {
                if (!solidPair(region, cursor, x + dx, floor, ceiling, z + dz)) return 0;
            }
        }
        return openings;
    }

    private static boolean solidPair(ChunkRegion level, BlockPos.Mutable cursor, int x, int floor,
                                     int ceiling, int z) {
        return level.getBlockState(cursor.set(x, floor, z)).isSolid()
                && level.getBlockState(cursor.set(x, ceiling, z)).isSolid();
    }
}
