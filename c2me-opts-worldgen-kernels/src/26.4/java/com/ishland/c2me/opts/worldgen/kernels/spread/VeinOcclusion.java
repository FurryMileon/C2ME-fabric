// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.spread;

import com.ishland.c2me.opts.worldgen.kernels.readzone.FeatureReads;
import com.ishland.c2me.opts.worldgen.kernels.readzone.RegionView;
import com.ishland.c2me.opts.worldgen.kernels.sculk.WorldgenHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.MultifaceSpreader;
import net.minecraft.world.level.block.SculkVeinBlock;
import net.minecraft.world.level.block.state.BlockState;

public final class VeinOcclusion {
    private VeinOcclusion() {}
    // A replacement block may supply a different canSpreadFrom predicate.
    private static final boolean PLAIN = Blocks.SCULK_VEIN.getClass() == SculkVeinBlock.class
            && WorldgenHooks.PLAIN_READS && FeatureReads.PLAIN && RegionView.unmodified(
            SculkVeinBlock.class, MultifaceSpreader.class, MultifaceSpreader.SpreadConfig.class,
            MultifaceSpreader.SpreadPos.class, Direction.class,
            MultifaceSpreader.SpreadType.class, MultifaceSpreader.SpreadType.SAME_POSITION.getClass(),
            MultifaceSpreader.SpreadType.SAME_PLANE.getClass(), MultifaceSpreader.SpreadType.WRAP_AROUND.getClass());

    private static final Direction[] ORDER = Direction.stream().toArray(Direction[]::new);
    private static final int ALL = (1 << ORDER.length) - 1;
    private static final int[] TANGENTS = tangents();

    private static int[] tangents() {
        var result = new int[ORDER.length];
        for (int i = 0; i < ORDER.length; i++) for (int j = 0; j < ORDER.length; j++) {
            if (ORDER[i].getAxis() != ORDER[j].getAxis()) result[i] |= 1 << j;
        }
        return result;
    }

    public static boolean supported(MultifaceSpreader spreader, WorldGenRegion level, BlockPos pos) {
        return PLAIN && ((SculkVeinBlock) Blocks.SCULK_VEIN).getSpreader() == spreader
                && pos.getClass() == BlockPos.class && level.isWithinWriteZone(pos);
    }

    private static boolean plainNeighborhood(WorldGenRegion world, BlockPos pos) {
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        if (y <= world.getMinY() || y >= world.getMaxY()) return false;
        for (int cx = (x - 1) >> 4; cx <= (x + 1) >> 4; ++cx) {
            for (int cz = (z - 1) >> 4; cz <= (z + 1) >> 4; ++cz) {
                var chunk = ((RegionView) world).c2me$featureChunk(cx, cz);
                if (chunk == null) return false;
                if ((cx != (x >> 4) || cz != (z >> 4))
                        && !world.isWithinWriteZone(new BlockPos(cx << 4, y, cz << 4))) return false;
                int low = chunk.getSectionIndex(y - 1), high = chunk.getSectionIndex(y + 1);
                if (!FeatureReads.plainSection(chunk.getSection(low))
                        || (low != high && !FeatureReads.plainSection(chunk.getSection(high)))) return false;
            }
        }
        return true;
    }

    public static long spread(MultifaceSpreader spreader, WorldGenRegion world, BlockPos pos,
                              BlockState supplied, boolean postProcess) {
        // Source eligibility uses the original argument throughout spreadAll, unlike the
        // current block at pos (which may already have changed on a failed setBlock).
        int faces = ALL, targets = ALL;
        if (supplied.is(Blocks.SCULK_VEIN)) {
            faces = 0;
            for (int i = 0; i < ORDER.length; ++i) if (MultifaceBlock.hasFace(supplied, ORDER[i])) faces |= 1 << i;
            targets &= ~faces;
        }
        long placed = 0;
        int blocked = 0;
        boolean checked = false;
        for (; faces != 0; faces &= faces - 1) {
            int face = Integer.numberOfTrailingZeros(faces);
            for (int pending = targets & TANGENTS[face]; pending != 0; pending &= pending - 1) {
                if ((blocked & Integer.lowestOneBit(pending)) != 0) continue;
                int next = Integer.numberOfTrailingZeros(pending);
                Direction toward = ORDER[next];
                if (!checked) checked = plainNeighborhood(world, pos);
                if (checked && blocked(world, pos, toward)) {
                    blocked |= 1 << next;
                    continue;
                }
                if (spreader.spreadFromFaceTowardDirection(supplied, world, pos, ORDER[face], toward, postProcess).isPresent()) placed++;
                // A failed attempt can also invoke a shape callback or a nested write.
                blocked = 0;
                checked = false;
            }
        }
        return placed;
    }

    private static boolean blocked(WorldGenRegion world, BlockPos pos, Direction toward) {
        var next = pos.relative(toward);
        var wall = world.getBlockState(next);
        boolean sculk = wall == Blocks.SCULK.defaultBlockState();
        if (!sculk && wall != Blocks.STONE.defaultBlockState() && wall != Blocks.DEEPSLATE.defaultBlockState()
                && wall != Blocks.DIRT.defaultBlockState()) return false;
        // SAME_PLANE targets the solid wall; WRAP_AROUND tests that same block's
        // opposite face. SAME_POSITION cannot attach to sculk or replace a solid origin.
        if (wall.canBeReplaced() || !wall.isFaceSturdy(world, next, toward.getOpposite())) return false;
        if (sculk) return true;
        var origin = world.getBlockState(pos);
        return (origin == Blocks.SCULK.defaultBlockState() && !origin.canBeReplaced())
                || (origin.is(Blocks.SCULK_VEIN) && MultifaceBlock.hasFace(origin, toward));
    }
}
