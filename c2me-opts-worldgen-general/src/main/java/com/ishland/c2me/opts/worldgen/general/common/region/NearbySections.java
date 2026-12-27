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

package com.ishland.c2me.opts.worldgen.general.common.region;

import com.ishland.c2me.opts.worldgen.general.mixin.region.HeightOwner;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.dimension.DimensionType;

public final class NearbySections {
    private final ServerWorld world;
    private final RegistryEntry<DimensionType> heightOwner;
    private final DimensionType geometry;

    private NearbySections(ServerWorld world, RegistryEntry<DimensionType> heightOwner, DimensionType geometry) {
        this.world = world;
        this.heightOwner = heightOwner;
        this.geometry = geometry;
    }

    /** Call from an exact region with a write radius of at least one. */
    public static NearbySections create(ChunkRegion world, int centerX, int centerZ) {
        if (!FeatureReads.PLAIN || world.getClass() != ChunkRegion.class) return null;

        RegionView snapshot = (RegionView) world;
        ProtoChunk center = snapshot.c2me$featureChunk(centerX, centerZ);
        if (center == null) return null;
        var owner = world.toServerWorld().getDimensionEntry();
        if (owner.getClass() != RegistryEntry.Reference.class && owner.getClass() != RegistryEntry.Direct.class) return null;
        var geometry = owner.value();
        int minY = geometry.minY(), height = geometry.height();
        if (height <= 0 || ((minY | height) & 15) != 0 || minY > Integer.MAX_VALUE - height) return null;
        return new NearbySections(world.toServerWorld(), owner, geometry);
    }

    // The caller has already checked the safe area and resolved the dependency. Use that exact chunk
    // rather than repeating the lookup in a parallel table or retaining a section across a write.
    public BlockState read(Chunk chunk, BlockPos pos) {
        if (chunk.getClass() != ProtoChunk.class || ((HeightOwner) chunk).c2me$heightOwner() != world
                || heightOwner.value() != geometry || pos == null
                || pos.getClass() != BlockPos.class && pos.getClass() != BlockPos.Mutable.class) return null;
        int y = pos.getY();
        int index = (y - geometry.minY()) >>> 4;
        ChunkSection[] row = chunk.getSectionArray();
        if (index >= row.length || row.length != (geometry.height() >>> 4)) return null;
        ChunkSection section = row[index];
        if (section == null || section.getClass() != ChunkSection.class) return null;
        if (section.isEmpty()) return Blocks.AIR.getDefaultState();
        return NibbleRead.read(section, pos.getX() & 15, y & 15, pos.getZ() & 15);
    }
}
