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

package com.ishland.c2me.opts.worldgen.vanilla.common.lichen;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.common.region.FeatureReads;
import com.ishland.c2me.opts.worldgen.general.common.region.RegionView;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.block.AirBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.FluidBlock;
import net.minecraft.block.GlowLichenBlock;
import net.minecraft.block.MultifaceBlock;
import net.minecraft.block.MultifaceGrowthBlock;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.util.Util;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.gen.feature.MultifaceGrowthFeature;

import java.util.List;

public final class LichenSearch {
    private static final boolean PLAIN = FeatureReads.PLAIN && WorldgenMixins.unmodified(MultifaceGrowthFeature.class,
            MultifaceBlock.class, MultifaceGrowthBlock.class, GlowLichenBlock.class, FluidBlock.class,
            Util.class, RegistryEntryList.Direct.class);

    private LichenSearch() {}

    // Called after the first failed attempt. No matching support means that neither
    // a shape callback nor a random draw can change the outcome of another retry.
    public static boolean canSkip(StructureWorldAccess level, BlockPos origin, Direction search, List<Direction> directions,
                                  RegistryEntryList.Direct<Block> supports) {
        if (!PLAIN || level.getClass() != ChunkRegion.class || directions.getClass() != ObjectArrayList.class
                || (origin.getClass() != BlockPos.class && origin.getClass() != BlockPos.Mutable.class)) return false;
        int x = origin.getX() + search.getOffsetX();
        int y = origin.getY() + search.getOffsetY();
        int z = origin.getZ() + search.getOffsetZ();
        ChunkRegion region = (ChunkRegion) level;
        var center = region.getCenterPos();
        if (center.x() != (x >> 4) || center.z() != (z >> 4) || y <= region.getBottomY() || y >= region.getTopYInclusive()) return false;
        var chunk = ((RegionView) region).c2me$featureChunk(x >> 4, z >> 4);
        if (chunk == null) return false;
        ChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
        if (!FeatureReads.plainSection(section)) return false;
        int sx = x & 15, sy = y & 15, sz = z & 15;
        boolean empty = section.isEmpty();
        if (!empty && holder(section.getBlockState(sx, sy, sz)) == null) return false;
        for (int i = 0; i < directions.size(); i++) {
            Direction side = directions.get(i);
            int nx = sx + side.getOffsetX(), ny = sy + side.getOffsetY(), nz = sz + side.getOffsetZ();
            // Horizontal neighbours can belong to a different generation task. A
            // vertical boundary still belongs to this task; check the next section.
            if ((nx | nz) >>> 4 != 0) return false;
            BlockState state;
            if ((ny >>> 4) != 0) {
                var adjacent = chunk.getSection(chunk.getSectionIndex(y + side.getOffsetY()));
                if (!FeatureReads.plainSection(adjacent)) return false;
                state = adjacent.isEmpty() ? Blocks.AIR.getDefaultState() : adjacent.getBlockState(nx, ny & 15, nz);
            } else {
                state = empty ? Blocks.AIR.getDefaultState() : section.getBlockState(nx, ny, nz);
            }
            var block = holder(state);
            if (block == null || supports.contains(block)) return false;
        }
        return true;
    }

    private static RegistryEntry<Block> holder(BlockState state) {
        if (state.getClass() != BlockState.class) return null;
        var type = state.getBlock().getClass();
        if (type != AirBlock.class && type != FluidBlock.class && type != GlowLichenBlock.class && type != Block.class) return null;
        var result = state.getRegistryEntry();
        return result.getClass() == RegistryEntry.Reference.class && result.hasKeyAndValue() ? result : null;
    }
}
