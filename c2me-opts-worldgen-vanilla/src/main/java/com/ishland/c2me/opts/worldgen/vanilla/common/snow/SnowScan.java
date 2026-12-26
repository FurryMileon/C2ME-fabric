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

package com.ishland.c2me.opts.worldgen.vanilla.common.snow;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.common.region.FeatureReads;
import com.ishland.c2me.opts.worldgen.general.common.region.RegionView;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.AirBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.gen.blockpredicate.BlockPredicate;
import net.minecraft.world.gen.blockpredicate.HasSturdyFacePredicate;
import net.minecraft.world.gen.blockpredicate.MatchingBlockTagPredicate;
import net.minecraft.world.gen.blockpredicate.SolidBlockPredicate;
import net.minecraft.world.gen.placementmodifier.EnvironmentScanPlacementModifier;

import java.util.function.Consumer;

public final class SnowScan {
    public static final boolean PLAIN_READS = FeatureReads.PLAIN
            && WorldgenMixins.unmodified(EnvironmentScanPlacementModifier.class, "modify")
            & WorldgenMixins.unmodified(MatchingBlockTagPredicate.class, "test")
            & WorldgenMixins.unmodified(SolidBlockPredicate.class, "test")
            & WorldgenMixins.unmodified(HasSturdyFacePredicate.class, "test")
            & WorldgenMixins.unmodified(BlockPos.Mutable.class, "mutableCopy", "move", "add", "setY");

    // BlockState's tag test calls a virtual Block method. Only share the read when
    // that method is the stock field getter. Resolve this once per block class.
    private static final ClassValue<Boolean> PLAIN_HOLDER = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod(FabricLoader.getInstance().isDevelopmentEnvironment() ? "getRegistryEntry" : "builtInRegistryHolder").getDeclaringClass() == Block.class;
            } catch (NoSuchMethodException | LinkageError unavailable) {
                return false;
            }
        }
    };

    private SnowScan() {}

    /** Returns false without emitting if this input requires the original modifier. */
    public static boolean tryScan(StructureWorldAccess level, BlockPos origin, Consumer<BlockPos> output,
                                  int dy, int steps, BlockPredicate sturdy) {
        if (!(level instanceof ChunkRegion region) || region.getClass() != ChunkRegion.class
                || origin == null || origin.getClass() != BlockPos.class
                || !region.isWithinSafeArea(origin)) return false;

        int startY = origin.getY();
        if (region.isOutOfHeightLimit(startY)) return false;
        int last = dy < 0 ? Math.max(startY - steps, region.getBottomY()) : Math.min(startY + steps, region.getTopYInclusive());
        var chunk = ((RegionView) region).c2me$featureChunk(origin.getX() >> 4, origin.getZ() >> 4);
        if (chunk == null) return false;

        int x = origin.getX() & 15;
        int z = origin.getZ() & 15;
        for (int y = startY; ; ) {
            int end = dy < 0 ? Math.max(y & ~15, last) : Math.min(y | 15, last);
            ChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
            if (!FeatureReads.plainSection(section)) return false;

            // ProtoChunk returns normal AIR here even if the stored values are cave
            // air or void air. Check its current tag below rather than assuming it.
            BlockState uniform = section.isEmpty() ? Blocks.AIR.getDefaultState() : null;
            do {
                BlockState state = uniform != null ? uniform : section.getBlockState(x, y & 15, z);
                if (state.getClass() != BlockState.class) return false;
                Block block = state.getBlock();
                Class<?> blockType = block.getClass();
                if (blockType != AirBlock.class && blockType != Block.class && !PLAIN_HOLDER.get(blockType)) return false;
                RegistryEntry.Reference<Block> holder = block.getRegistryEntry();
                if (holder.getClass() != RegistryEntry.Reference.class) return false;

                boolean air = holder.isIn(BlockTags.AIR);
                if (y == startY && !air) return true;
                // Vanilla tests the final position even if it just failed the air tag.
                // Keep the real shape callback there. For a pack tagging non-air as
                // air, leave any dynamic callbacks and the whole search to vanilla.
                if (sturdy != null) {
                    if (!air) {
                        var target = origin.mutableCopy().setY(y);
                        if (sturdy.test(level, target)) output.accept(target);
                        return true;
                    }
                    if (blockType != AirBlock.class || (block != Blocks.AIR && block != Blocks.CAVE_AIR
                            && block != Blocks.VOID_AIR)) return false;
                } else if (state.isSolid()) {
                    output.accept(origin.mutableCopy().setY(y));
                    return true;
                }
                if (!air) return true;
                if (uniform != null) y = end;
                if (y == last) return true;
                y += dy;
            } while ((y >> 4) == (end >> 4));
        }
    }

}
