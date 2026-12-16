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

package com.ishland.c2me.opts.worldgen.vanilla.common.spring;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.common.region.FeatureReads;
import com.ishland.c2me.opts.worldgen.general.common.region.RegionView;
import com.ishland.c2me.opts.worldgen.general.common.region.SectionData;
import net.minecraft.block.AirBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PillarBlock;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.gen.feature.SpringFeature;

public final class SpringEligibility {
    private static final boolean PLAIN = FeatureReads.PLAIN && WorldgenMixins.unmodified(SpringFeature.class,
            RegistryEntryList.Direct.class, Blocks.class, PillarBlock.class);

    private SpringEligibility() {}

    /** A veto only. Possible placements and any unproved layout continue in the original method. */
    public static boolean rejects(SpringFeature spring, StructureWorldAccess level, BlockPos origin) {
        if (!PLAIN || !(level instanceof ChunkRegion region) || region.getClass() != ChunkRegion.class
                || !(level instanceof RegionView view)
                || (origin.getClass() != BlockPos.class && origin.getClass() != BlockPos.Mutable.class)
                || !spring.requiresBlockBelow() || spring.rockCount() != 4 || spring.holeCount() != 1
                || !(spring.validBlocks() instanceof RegistryEntryList.Direct<Block> rocks)) return false;

        int x = origin.getX(), y = origin.getY(), z = origin.getZ();
        int sx = x & 15, sy = y & 15, sz = z & 15;
        // One chunk only: do not skip a neighbour lookup that can warn about its write zone or fail.
        if (sx == 0 || sx == 15 || sz == 0 || sz == 15) return false;
        var chunk = view.c2me$featureChunk(x >> 4, z >> 4);
        if (chunk == null) return false;
        var center = region.getCenterPos();
        if (center.x() != (x >> 4) || center.z() != (z >> 4) || y <= chunk.getBottomY() || y > chunk.getTopYInclusive()) return false;

        int index = chunk.getSectionIndex(y);
        var section = chunk.getSection(index);
        var lower = sy == 0 ? chunk.getSection(index - 1) : section;
        if (!SectionData.plain(section) || (lower != section && !SectionData.plain(lower))) return false;

        // Read each neighbour once. Prove all five membership calls are plain before vetoing,
        // even if the air count is already impossible (a custom block may have a holder callback).
        BlockState emptySide = airIfEmpty(section);
        BlockState west = read(section, emptySide, sx - 1, sy, sz);
        var w = plainHolder(west);
        if (w == null) return false;
        BlockState east = read(section, emptySide, sx + 1, sy, sz);
        var e = plainHolder(east);
        if (e == null) return false;
        BlockState north = read(section, emptySide, sx, sy, sz - 1);
        var n = plainHolder(north);
        if (n == null) return false;
        BlockState south = read(section, emptySide, sx, sy, sz + 1);
        var s = plainHolder(south);
        if (s == null) return false;
        BlockState down = read(lower, lower == section ? emptySide : airIfEmpty(lower), sx, (sy - 1) & 15, sz);
        var d = plainHolder(down);
        if (d == null) return false;

        // isEmptyBlock on the stock region means isAir, independent of rock membership.
        if (bit(west.isAir()) + bit(east.isAir()) + bit(north.isAir()) + bit(south.isAir()) + bit(down.isAir()) != 1) {
            return true;
        }
        // The enclosing vanilla check above has already used this Direct set. For
        // stock reference holders, contains is exactly the BlockState.is(set) test.
        return bit(rocks.contains(w)) + bit(rocks.contains(e)) + bit(rocks.contains(n))
                + bit(rocks.contains(s)) + bit(rocks.contains(d)) != 4;
    }

    /** ProtoChunk returns canonical air instead of consulting an all-air section's palette. */
    private static BlockState airIfEmpty(ChunkSection section) {
        return section.isEmpty() ? Blocks.AIR.getDefaultState() : null;
    }

    private static BlockState read(ChunkSection section, BlockState empty, int x, int y, int z) {
        return empty != null ? empty : section.getBlockState(x, y, z);
    }

    private static RegistryEntry<Block> plainHolder(BlockState state) {
        if (state.getClass() != BlockState.class) return null;
        Class<?> type = state.getBlock().getClass();
        if (type != Block.class && type != PillarBlock.class && type != AirBlock.class) return null;
        var holder = state.getRegistryEntry();
        return holder.getClass() == RegistryEntry.Reference.class ? holder : null;
    }

    private static int bit(boolean value) {
        return value ? 1 : 0;
    }
}
