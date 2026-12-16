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

import com.ishland.c2me.base.common.util.WorldgenMixins;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.chunk.light.LightSourceView;
import net.minecraft.world.dimension.DimensionType;

public final class NearbySections {
    private static final boolean PLAIN = FeatureReads.PLAIN && WorldgenMixins.unmodified(LightSourceView.class);
    private static final int CENTER_SLOT = 1 | (1 << 2);

    private final int x0, z0;
    private final RegistryEntry<DimensionType> heightOwner;
    private final DimensionType geometry;
    private final ChunkSection[][] rows;

    // Only a hint into the immutable row table. An atomic int read can observe any
    // previously validated address: equality still proves that exact slot is in bounds.
    private int lastAddress = CENTER_SLOT;

    private NearbySections(int x0, int z0, RegistryEntry<DimensionType> heightOwner, DimensionType geometry,
                           ChunkSection[][] rows) {
        this.x0 = x0;
        this.z0 = z0;
        this.heightOwner = heightOwner;
        this.geometry = geometry;
        this.rows = rows;
    }

    /** Call from an exact region with a write radius of at least one. */
    public static NearbySections create(ChunkRegion world, int centerX, int centerZ) {
        // A 3x3 footprint must fit in block coordinates; the caller checks the write zone.
        if (!PLAIN || world.getClass() != ChunkRegion.class
                || centerX <= (Integer.MIN_VALUE >> 4) || centerX >= (Integer.MAX_VALUE >> 4)
                || centerZ <= (Integer.MIN_VALUE >> 4) || centerZ >= (Integer.MAX_VALUE >> 4)) return null;

        RegionView snapshot = (RegionView) world;
        ProtoChunk center = snapshot.c2me$featureChunk(centerX, centerZ);
        if (center == null) return null;
        var owner = world.toServerWorld().getDimensionEntry();
        if (owner.getClass() != RegistryEntry.Reference.class && owner.getClass() != RegistryEntry.Direct.class) return null;
        var geometry = owner.value();
        int minY = geometry.minY(), height = geometry.height();
        if (height <= 0 || ((minY | height) & 15) != 0 || minY > Integer.MAX_VALUE - height) return null;
        int sectionCount = height >>> 4;
        var centerRow = center.getSectionArray();
        if (centerRow.length != sectionCount) return null;

        int startX = centerX - 1, startZ = centerZ - 1;
        var rows = new ChunkSection[16][];
        rows[CENTER_SLOT] = centerRow;
        for (int dz = 0; dz < 3; dz++) {
            for (int dx = 0; dx < 3; dx++) {
                int slot = dx | (dz << 2);
                if (slot == CENTER_SLOT) continue;
                var chunk = snapshot.c2me$featureChunk(startX + dx, startZ + dz);
                if (chunk != null) {
                    var row = chunk.getSectionArray();
                    if (row.length == sectionCount) rows[slot] = row;
                }
            }
        }
        return new NearbySections(startX << 4, startZ << 4, owner, geometry, rows);
    }

    public BlockState read(BlockPos pos) {
        if (pos == null || (pos.getClass() != BlockPos.class && pos.getClass() != BlockPos.Mutable.class)) {
            return null;
        }
        if (heightOwner.value() != geometry) return null;
        int dx = pos.getX() - x0, dz = pos.getZ() - z0;
        int y = pos.getY(), dy = y - geometry.minY();
        int address = lastAddress;
        ChunkSection[] row;
        // The low four bits encode the row slot, not Y. Compare section coordinates
        // without using the low four bits of any of the three positions.
        if ((((dx ^ ((address & 3) << 4)) | (dz ^ ((address & 12) << 2)) | (dy ^ address)) >>> 4) == 0) {
            row = rows[address & 15];
        } else {
            if (((dx | dz) >>> 6) != 0) return null;
            int slot = (dx >>> 4) | ((dz >>> 4) << 2);
            row = rows[slot];
            if (row == null || (dy >>> 4) >= row.length) return null;
            address = (dy & ~15) | slot;
            lastAddress = address;
        }

        // Slots are deliberately loaded live, including when the address repeats.
        ChunkSection section = row[address >>> 4];
        if (section == null || section.getClass() != ChunkSection.class) return null;
        if (section.isEmpty()) return Blocks.AIR.getDefaultState();
        return NibbleRead.read(section, pos.getX() & 15, y & 15, pos.getZ() & 15);
    }
}
