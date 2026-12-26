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

package com.ishland.c2me.threading.lighting;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockQueries;
import net.minecraft.world.chunk.ChunkNibbleArray;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.PaletteProvider;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.chunk.light.ChunkBlockLightProvider;
import net.minecraft.world.chunk.light.ChunkSkyLight;
import net.minecraft.world.chunk.light.ChunkSkyLightProvider;

/**
 * Which light shortcuts apply. Each names the vanilla methods it replaces or skips; if a mod changes one of
 * them, vanilla's code runs instead. Checks on an engine name both, which also covers what they inherit.
 */
public final class LightPaths {
    private LightPaths() {}

    public static final boolean SHAPES =
            WorldgenMixins.unmodified(ChunkSkyLightProvider.class, "shapesCoverFullCube", "getOpaqueShape",
                    "isTrivialForLighting")
            & WorldgenMixins.unmodified(ChunkBlockLightProvider.class, "shapesCoverFullCube", "getOpaqueShape",
                    "isTrivialForLighting")
            & WorldgenMixins.unmodified(VoxelShapes.class, "unionCoversFullCube", "empty");

    public static final boolean SKY_COLUMNS =
            WorldgenMixins.unmodified(ChunkSkyLightProvider.class, "propagateLight", "getSkyLight")
            & WorldgenMixins.unmodified(ChunkSkyLight.class, "get")
            & WorldgenMixins.unmodified(ChunkNibbleArray.class, "set", "asByteArray");

    public static final boolean SKY_SOURCES =
            WorldgenMixins.unmodified(ChunkSkyLight.class, "refreshSurfaceY", "calculateSurfaceY",
                    "faceBlocksLight", "set", "fill", "getPackedIndex", "convertMinY")
            & WorldgenMixins.unmodified(ChunkSection.class, "getBlockState", "isEmpty", "getBlockStateContainer")
            & WorldgenMixins.unmodified(PalettedContainer.class, "get")
            & WorldgenMixins.unmodified(PaletteProvider.class, "computeIndex")
            & WorldgenMixins.unmodified(ProtoChunk.class, "getHighestNonEmptySection", "getSection",
                    "getSectionArray", "sectionIndexToCoord")
            & WorldgenMixins.unmodified(WorldChunk.class, "getHighestNonEmptySection", "getSection",
                    "getSectionArray", "sectionIndexToCoord")
            & WorldgenMixins.unmodified(ChunkSkyLightProvider.class, "getOpaqueShape", "isTrivialForLighting")
            & WorldgenMixins.unmodified(VoxelShapes.class, "unionCoversFullCube", "empty");

    public static final boolean SOURCE_SCAN =
            // Both pass the bounds of a whole section.
            WorldgenMixins.unmodified(ProtoChunk.class, "forEachLightSource", "forEachBlockMatchingPredicate",
                    "method_51523")
            & WorldgenMixins.unmodified(WorldChunk.class, "forEachLightSource", "forEachBlockMatchingPredicate",
                    "method_51523")
            & WorldgenMixins.unmodified(BlockQueries.class, "iterateOverSectionBlocks")
            & WorldgenMixins.unmodified(ChunkSection.class, "getBlockState", "getBlockStateContainer")
            & WorldgenMixins.unmodified(PalettedContainer.class, "get")
            & WorldgenMixins.unmodified(PaletteProvider.class, "computeIndex");
}
