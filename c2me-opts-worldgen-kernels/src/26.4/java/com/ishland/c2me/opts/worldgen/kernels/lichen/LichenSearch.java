// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.lichen;

import com.ishland.c2me.opts.worldgen.kernels.readzone.FeatureReads;
import com.ishland.c2me.opts.worldgen.kernels.readzone.RegionView;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Util;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.GlowLichenBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.MultifaceSpreadeableBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.feature.MultifaceGrowthFeature;

import java.util.List;

public final class LichenSearch {
    private static final boolean PLAIN = FeatureReads.PLAIN && RegionView.unmodified(MultifaceGrowthFeature.class,
            MultifaceBlock.class, MultifaceSpreadeableBlock.class, GlowLichenBlock.class, LiquidBlock.class,
            Util.class, HolderSet.Direct.class);

    private LichenSearch() {}

    // Called after the first failed attempt. No matching support means that neither
    // a shape callback nor a random draw can change the outcome of another retry.
    public static boolean canSkip(WorldGenLevel level, BlockPos origin, Direction search, List<Direction> directions,
                                  HolderSet.Direct<Block> supports) {
        if (!PLAIN || level.getClass() != WorldGenRegion.class || directions.getClass() != ObjectArrayList.class
                || (origin.getClass() != BlockPos.class && origin.getClass() != BlockPos.MutableBlockPos.class)) return false;
        int x = origin.getX() + search.getStepX();
        int y = origin.getY() + search.getStepY();
        int z = origin.getZ() + search.getStepZ();
        WorldGenRegion region = (WorldGenRegion) level;
        var center = region.getCenter();
        if (center.x() != (x >> 4) || center.z() != (z >> 4) || y <= region.getMinY() || y >= region.getMaxY()) return false;
        var chunk = ((RegionView) region).c2me$featureChunk(x >> 4, z >> 4);
        if (chunk == null) return false;
        LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
        if (!FeatureReads.plainSection(section)) return false;
        int sx = x & 15, sy = y & 15, sz = z & 15;
        boolean empty = section.hasOnlyAir();
        if (!empty && holder(section.getBlockState(sx, sy, sz)) == null) return false;
        for (int i = 0; i < directions.size(); i++) {
            Direction side = directions.get(i);
            int nx = sx + side.getStepX(), ny = sy + side.getStepY(), nz = sz + side.getStepZ();
            // Horizontal neighbours can belong to a different generation task. A
            // vertical boundary still belongs to this task; check the next section.
            if ((nx | nz) >>> 4 != 0) return false;
            BlockState state;
            if ((ny >>> 4) != 0) {
                var adjacent = chunk.getSection(chunk.getSectionIndex(y + side.getStepY()));
                if (!FeatureReads.plainSection(adjacent)) return false;
                state = adjacent.hasOnlyAir() ? Blocks.AIR.defaultBlockState() : adjacent.getBlockState(nx, ny & 15, nz);
            } else {
                state = empty ? Blocks.AIR.defaultBlockState() : section.getBlockState(nx, ny, nz);
            }
            var block = holder(state);
            if (block == null || supports.contains(block)) return false;
        }
        return true;
    }

    private static Holder<Block> holder(BlockState state) {
        if (state.getClass() != BlockState.class) return null;
        var type = state.getBlock().getClass();
        if (type != AirBlock.class && type != LiquidBlock.class && type != GlowLichenBlock.class && type != Block.class) return null;
        var result = state.typeHolder();
        return result.getClass() == Holder.Reference.class && result.isBound() ? result : null;
    }
}
