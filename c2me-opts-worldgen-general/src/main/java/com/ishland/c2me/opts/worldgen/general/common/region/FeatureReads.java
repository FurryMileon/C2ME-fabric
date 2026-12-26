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
import com.ishland.c2me.opts.worldgen.general.mixin.region.BlockPaletteAccess;
import net.minecraft.block.AirBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.collection.EmptyPaletteStorage;
import net.minecraft.util.collection.IdList;
import net.minecraft.util.collection.Int2ObjectBiMap;
import net.minecraft.util.collection.PackedIntegerArray;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3i;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.chunk.ArrayPalette;
import net.minecraft.world.chunk.BiMapPalette;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.IdListPalette;
import net.minecraft.world.chunk.PaletteProvider;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.SingularPalette;
import net.minecraft.world.dimension.DimensionType;

/** A short-lived proof for a read, not a cache of block states across placements. */
public final class FeatureReads {
    private FeatureReads() {}

    // A read path may look a block up in its section itself, read fewer blocks than vanilla, or in another order.
    // Classes named without methods take no part in that beyond what vanilla does with them.
    public static final boolean PLAIN = WorldgenMixins.unmodified(ChunkRegion.class, "getBlockState", "getFluidState",
            "testBlockState", "isAir", "getChunk", "assertInSafeArea", "isWithinSafeArea", "toServerWorld",
            "getCenterPos", "getDimension", "getBottomY", "getHeight", "getTopYInclusive", "isOutOfHeightLimit",
            "getSectionIndex", "getBottomSectionCoord", "countVerticalSections", "sectionCoordToIndex")
            & WorldgenMixins.unmodified(ServerWorld.class, "getDimension", "getDimensionEntry", "getBottomY",
            "getHeight", "getTopYInclusive", "isOutOfHeightLimit")
            & WorldgenMixins.unmodified(DimensionType.class, "minY", "height")
            & WorldgenMixins.unmodified(ChunkSection.class, "getBlockState", "getFluidState", "isEmpty",
            "getBlockStateContainer")
            & WorldgenMixins.unmodified(PalettedContainer.class, "get")
            & WorldgenMixins.unmodified(PaletteProvider.class, "computeIndex", "getSideLength", "getIdList")
            & WorldgenMixins.unmodified(IdList.class, "get")
            & WorldgenMixins.unmodified(BlockState.class, "getBlock", "getRegistryEntry", "getFluidState", "isAir",
            "isSolid", "is", "isIn")
            & WorldgenMixins.unmodified(Block.class, "getRegistryEntry", "getDefaultState")
            & WorldgenMixins.unmodified(BlockPos.class, BlockPos.Mutable.class, ChunkSectionPos.class, Vec3i.class,
            Direction.class, PackedIntegerArray.class, EmptyPaletteStorage.class, SingularPalette.class,
            ArrayPalette.class, BiMapPalette.class, IdListPalette.class, Int2ObjectBiMap.class, AirBlock.class,
            RegistryEntry.Reference.class, RegistryEntry.Direct.class);

    // Class.getNestHost() enters the VM on JDK 25. A class's nest is stable, so
    // remember the last successful type without retaining a palette or a world.
    // A concurrent miss only repeats the same proof. Check instance fields on every read.
    private static volatile Class<?> lastPlainProvider;

    private static boolean plainProvider(Class<?> type) {
        if (type == lastPlainProvider) return true;
        if (type.getNestHost() != PaletteProvider.class) return false;
        lastPlainProvider = type;
        return true;
    }

    public static boolean plainSection(ChunkSection section) {
        if (section.getClass() != ChunkSection.class) return false;
        var states = section.getBlockStateContainer();
        if (states.getClass() != PalettedContainer.class) return false;
        var strategy = ((BlockPaletteAccess) states).c2me$blockStrategy();
        return plainProvider(strategy.getClass()) && strategy.getSideLength() == 16
                && strategy.getIdList() == Block.STATE_IDS;
    }
}
