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
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerLightingProvider;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockQueries;
import net.minecraft.world.chunk.ChunkNibbleArray;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.PaletteProvider;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.chunk.light.BlockLightStorage;
import net.minecraft.world.chunk.light.ChunkBlockLightProvider;
import net.minecraft.world.chunk.light.ChunkLightProvider;
import net.minecraft.world.chunk.light.ChunkSkyLight;
import net.minecraft.world.chunk.light.ChunkSkyLightProvider;
import net.minecraft.world.chunk.light.SkyLightStorage;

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

    /** Whether the block engine's calls from light tasks may run beside the sky engine's. */
    public static final boolean HANDOVER;

    /** Whether {@link com.ishland.c2me.threading.lighting.own.OwnLight} may stand in for initial increases. */
    public static final boolean OWN_LIGHT;

    /**
     * Whether the two engines may run at once: nothing a mod changed may run inside either, or order them.
     */
    public static final boolean SPLIT =
            WorldgenMixins.unmodified(ServerLightingProvider.class, "runTasks", "tick", "doLightUpdates")
            & WorldgenMixins.unmodified(ChunkSkyLightProvider.class, "doLightUpdates", "checkForLightUpdate",
                    "processLightDecreases", "processLightIncreases", "propagateLightDecrease",
                    "propagateLightIncrease", "queueLightDecrease", "queueLightIncrease", "clearChunkCache",
                    "getChunk", "getStateForLighting", "getOpacity", "shapesCoverFullCube", "getSkyLight",
                    "exitsChunkXZ", "getNumberOfSectionsBelowPos", "method_51586", "method_51587",
                    "method_51590", "method_51591", "getSkyLightOrDefault", "isMaxLightLevel", "getOpaqueShape",
                    "isTrivialForLighting")
            & WorldgenMixins.unmodified(ChunkBlockLightProvider.class, "doLightUpdates", "checkForLightUpdate",
                    "processLightDecreases", "processLightIncreases", "propagateLightDecrease",
                    "propagateLightIncrease", "queueLightDecrease", "queueLightIncrease", "clearChunkCache",
                    "getChunk", "getStateForLighting", "getOpacity", "shapesCoverFullCube",
                    "getLightSourceLuminance", "getOpaqueShape", "isTrivialForLighting")
            & WorldgenMixins.unmodified(ChunkNibbleArray.class, "get", "set")
            & WorldgenMixins.unmodified(BlockState.class, "getOpacity")
            & WorldgenMixins.unmodified(ChunkLightProvider.PackedInfo.class, "getLightLevel", "isTrivial",
                    "forceSet", "isDirectionBitSet", "packWithOneDirectionCleared")
            & WorldgenMixins.unmodified(SkyLightStorage.class, "updateLight", "notifyChanges", "set", "get",
                    "getLightSection", "hasSection", "isSectionInEnabledColumn", "isAtOrAboveTopmostSection",
                    "getTopSectionForColumn", "getMinSectionY", "isAboveMinHeight")
            & WorldgenMixins.unmodified(BlockLightStorage.class, "updateLight", "notifyChanges", "set", "get",
                    "getLightSection", "hasSection", "isSectionInEnabledColumn")
            & WorldgenMixins.unmodified(SkyLightStorage.Data.class, "get", "clearCache", "replaceWithCopy")
            & WorldgenMixins.unmodified(BlockLightStorage.Data.class, "get", "clearCache", "replaceWithCopy");

    static {
        HANDOVER = SPLIT & SOURCE_SCAN
                & WorldgenMixins.unmodified(ServerLightingProvider.class, "setSectionStatus", "setColumnEnabled",
                        "propagateLight", "checkBlock", "enqueueSectionData", "setRetainData")
                & WorldgenMixins.unmodified(ChunkSkyLightProvider.class, "setSectionStatus", "setColumnEnabled",
                        "setRetainColumn", "propagateLight", "checkBlock", "enqueueSectionData")
                & WorldgenMixins.unmodified(ChunkBlockLightProvider.class, "setSectionStatus", "setColumnEnabled",
                        "setRetainColumn", "propagateLight", "checkBlock", "enqueueSectionData")
                & WorldgenMixins.unmodified(SkyLightStorage.class, "setSectionStatus", "setColumnEnabled",
                        "setRetainColumn", "enqueueSectionData", "setSectionPropagation", "createSection",
                        "onLoadSection", "onUnloadSection", "queueForRemoval", "queueForUpdate")
                & WorldgenMixins.unmodified(BlockLightStorage.class, "setSectionStatus", "setColumnEnabled",
                        "setRetainColumn", "enqueueSectionData", "setSectionPropagation", "createSection",
                        "onLoadSection", "onUnloadSection", "queueForRemoval", "queueForUpdate");
        OWN_LIGHT = SPLIT & SKY_COLUMNS & SOURCE_SCAN & SHAPES
                & WorldgenMixins.unmodified(ServerLightingProvider.class, "light", "propagateLight", "enqueue")
                & WorldgenMixins.unmodified(ChunkSkyLightProvider.class, "propagateLight", "queueLightIncrease",
                        "processLightIncreases", "needsLightUpdate")
                & WorldgenMixins.unmodified(ChunkBlockLightProvider.class, "propagateLight", "queueLightIncrease",
                        "processLightIncreases", "needsLightUpdate")
                & WorldgenMixins.unmodified(SkyLightStorage.class, "hasSection", "isSectionInEnabledColumn", "set",
                        "enqueueSectionData", "queueForRemoval", "updateLight", "createSection", "setColumnEnabled")
                & WorldgenMixins.unmodified(BlockLightStorage.class, "hasSection", "set", "enqueueSectionData",
                        "queueForRemoval", "updateLight", "createSection")
                & WorldgenMixins.unmodified(ChunkSkyLight.class, "get", "set", "fill")
                & WorldgenMixins.unmodified(ChunkSection.class, "getBlockStateContainer", "hasAny")
                // Every write has to be counted.
                & WorldgenMixins.unmodified(PalettedContainer.class, "get", "swap", "setInternal", "fillUnsafe",
                        "readPacket", "onResize")
                & WorldgenMixins.unmodified(BlockState.class, "getOpacity", "isOpaque", "hasSidedTransparency",
                        "getCullingFace", "getLuminance")
                & WorldgenMixins.unmodified(ProtoChunk.class, "setBlockState", "getSection", "getChunkSkyLight")
                & WorldgenMixins.unmodified(WorldChunk.class, "setBlockState", "getSection", "getChunkSkyLight");
    }
}
