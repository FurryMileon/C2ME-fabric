// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.snow;

import com.ishland.c2me.opts.worldgen.kernels.readzone.FeatureReads;
import com.ishland.c2me.opts.worldgen.kernels.readzone.RegionView;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate;
import net.minecraft.world.level.levelgen.blockpredicates.HasSturdyFacePredicate;
import net.minecraft.world.level.levelgen.blockpredicates.MatchingBlockTagPredicate;
import net.minecraft.world.level.levelgen.blockpredicates.SolidPredicate;
import net.minecraft.world.level.levelgen.blockpredicates.StateTestingPredicate;
import net.minecraft.world.level.levelgen.placement.EnvironmentScanPlacement;
import net.minecraft.world.level.levelgen.placement.PlacementContext;

import java.util.function.Consumer;

public final class SnowScan {
    public static final boolean PLAIN_READS = FeatureReads.PLAIN && RegionView.unmodified(HasSturdyFacePredicate.class,
            EnvironmentScanPlacement.class, PlacementContext.class, StateTestingPredicate.class,
            MatchingBlockTagPredicate.class, SolidPredicate.class);

    // BlockState's tag test calls a virtual Block method. Only share the read when
    // that method is the stock field getter. Resolve this once per block class.
    private static final ClassValue<Boolean> PLAIN_HOLDER = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod("builtInRegistryHolder").getDeclaringClass() == Block.class;
            } catch (NoSuchMethodException | LinkageError unavailable) {
                return false;
            }
        }
    };

    private SnowScan() {}

    /** Returns false without emitting if this input requires the original modifier. */
    public static boolean tryScan(WorldGenLevel level, BlockPos origin, Consumer<BlockPos> output,
                                  int dy, int steps, BlockPredicate sturdy) {
        if (!(level instanceof WorldGenRegion region) || region.getClass() != WorldGenRegion.class
                || origin == null || origin.getClass() != BlockPos.class
                || !region.isWithinWriteZone(origin)) return false;

        int startY = origin.getY();
        if (region.isOutsideBuildHeight(startY)) return false;
        int last = dy < 0 ? Math.max(startY - steps, region.getMinY()) : Math.min(startY + steps, region.getMaxY());
        var chunk = ((RegionView) region).c2me$featureChunk(origin.getX() >> 4, origin.getZ() >> 4);
        if (chunk == null) return false;

        int x = origin.getX() & 15;
        int z = origin.getZ() & 15;
        for (int y = startY; ; ) {
            int end = dy < 0 ? Math.max(y & ~15, last) : Math.min(y | 15, last);
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
            if (!FeatureReads.plainSection(section)) return false;

            // ProtoChunk returns normal AIR here even if the stored values are cave
            // air or void air. Check its current tag below rather than assuming it.
            BlockState uniform = section.hasOnlyAir() ? Blocks.AIR.defaultBlockState() : null;
            do {
                BlockState state = uniform != null ? uniform : section.getBlockState(x, y & 15, z);
                if (state.getClass() != BlockState.class) return false;
                Block block = state.getBlock();
                Class<?> blockType = block.getClass();
                if (blockType != AirBlock.class && blockType != Block.class && !PLAIN_HOLDER.get(blockType)) return false;
                Holder.Reference<Block> holder = block.builtInRegistryHolder();
                if (holder.getClass() != Holder.Reference.class) return false;

                boolean air = holder.is(BlockTags.AIR);
                if (y == startY && !air) return true;
                // Vanilla tests the final position even if it just failed the air tag.
                // Keep the real shape callback there. For a pack tagging non-air as
                // air, leave any dynamic callbacks and the whole search to vanilla.
                if (sturdy != null) {
                    if (!air) {
                        var target = origin.mutable().setY(y);
                        if (sturdy.test(level, target)) output.accept(target);
                        return true;
                    }
                    if (blockType != AirBlock.class || (block != Blocks.AIR && block != Blocks.CAVE_AIR
                            && block != Blocks.VOID_AIR)) return false;
                } else if (state.isSolid()) {
                    output.accept(origin.mutable().setY(y));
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
