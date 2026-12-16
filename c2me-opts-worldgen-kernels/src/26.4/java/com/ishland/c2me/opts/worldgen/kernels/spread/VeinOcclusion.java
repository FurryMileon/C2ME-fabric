// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.spread;

import com.ishland.c2me.opts.worldgen.kernels.readzone.RegionView;
import com.ishland.c2me.opts.worldgen.kernels.sculk.WorldgenHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.MultifaceSpreader;
import net.minecraft.world.level.block.SculkVeinBlock;

public final class VeinOcclusion {
    private VeinOcclusion() {}
    private static final boolean PLAIN = WorldgenHooks.PLAIN_READS && RegionView.unmodified(
            SculkVeinBlock.class, MultifaceSpreader.class, MultifaceSpreader.SpreadConfig.class,
            MultifaceSpreader.SpreadPos.class, Direction.class,
            MultifaceSpreader.SpreadType.class, MultifaceSpreader.SpreadType.SAME_POSITION.getClass(),
            MultifaceSpreader.SpreadType.SAME_PLANE.getClass(), MultifaceSpreader.SpreadType.WRAP_AROUND.getClass());

    public static boolean supported(MultifaceSpreader spreader, WorldGenRegion level, BlockPos pos) {
        if (!PLAIN || !(Blocks.SCULK_VEIN instanceof SculkVeinBlock vein) || vein.getSpreader() != spreader
                || pos.getClass() != BlockPos.class) return false;
        int x = pos.getX(), z = pos.getZ();
        // Every possible support and corner must be readable without crossing a chunk boundary.
        return (x & 15) > 0 && (x & 15) < 15 && (z & 15) > 0 && (z & 15) < 15
                && pos.getY() > level.getMinY() && pos.getY() < level.getMaxY()
                && level.isWithinWriteZone(pos) && ((RegionView) level).c2me$plainProtoChunk(x >> 4, z >> 4);
    }

    public static boolean blocked(WorldGenRegion world, BlockPos pos, Direction toward) {
        var next = pos.relative(toward);
        var wall = world.getBlockState(next);
        boolean sculk = wall == Blocks.SCULK.defaultBlockState();
        if (!sculk && wall != Blocks.STONE.defaultBlockState() && wall != Blocks.DEEPSLATE.defaultBlockState()
                && wall != Blocks.DIRT.defaultBlockState()) return false;
        // SAME_PLANE targets the solid wall. WRAP_AROUND tests that same block's
        // opposite face. SAME_POSITION cannot attach to sculk or replace a solid
        // origin. Read the actual origin: attemptPlaceSculk ignores a failed set.
        if (wall.canBeReplaced() || !wall.isFaceSturdy(world, next, toward.getOpposite())) return false;
        if (sculk) return true;
        var origin = world.getBlockState(pos);
        return (origin == Blocks.SCULK.defaultBlockState() && !origin.canBeReplaced())
                || (origin.is(Blocks.SCULK_VEIN) && MultifaceBlock.hasFace(origin, toward));
    }
}
