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

package com.ishland.c2me.opts.worldgen.vanilla.common.sculk;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.common.region.FeatureReads;
import com.ishland.c2me.opts.worldgen.general.common.region.RegionView;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.MultifaceBlock;
import net.minecraft.block.MultifaceGrower;
import net.minecraft.block.SculkVeinBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.ChunkRegion;

public final class VeinOcclusion {
    private VeinOcclusion() {}
    // A replacement block may supply a different canSpreadFrom predicate.
    private static final boolean PLAIN = Blocks.SCULK_VEIN.getClass() == SculkVeinBlock.class
            && WorldgenHooks.PLAIN_READS && FeatureReads.PLAIN && WorldgenMixins.unmodified(
            SculkVeinBlock.class, MultifaceGrower.class, MultifaceGrower.GrowChecker.class,
            MultifaceGrower.GrowPos.class, Direction.class,
            MultifaceGrower.GrowType.class, MultifaceGrower.GrowType.SAME_POSITION.getClass(),
            MultifaceGrower.GrowType.SAME_PLANE.getClass(), MultifaceGrower.GrowType.WRAP_AROUND.getClass());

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

    public static boolean supported(MultifaceGrower spreader, ChunkRegion level, BlockPos pos) {
        return PLAIN && ((SculkVeinBlock) Blocks.SCULK_VEIN).getGrower() == spreader
                && pos.getClass() == BlockPos.class && level.isWithinSafeArea(pos);
    }

    private static boolean plainNeighborhood(ChunkRegion world, BlockPos pos) {
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        if (y <= world.getBottomY() || y >= world.getTopYInclusive()) return false;
        for (int cx = (x - 1) >> 4; cx <= (x + 1) >> 4; ++cx) {
            for (int cz = (z - 1) >> 4; cz <= (z + 1) >> 4; ++cz) {
                var chunk = ((RegionView) world).c2me$featureChunk(cx, cz);
                if (chunk == null) return false;
                if ((cx != (x >> 4) || cz != (z >> 4))
                        && !world.isWithinSafeArea(new BlockPos(cx << 4, y, cz << 4))) return false;
                int low = chunk.getSectionIndex(y - 1), high = chunk.getSectionIndex(y + 1);
                if (!FeatureReads.plainSection(chunk.getSection(low))
                        || (low != high && !FeatureReads.plainSection(chunk.getSection(high)))) return false;
            }
        }
        return true;
    }

    public static long spread(MultifaceGrower spreader, ChunkRegion world, BlockPos pos,
                              BlockState supplied, boolean postProcess) {
        // Source eligibility uses the original argument throughout spreadAll, unlike the
        // current block at pos (which may already have changed on a failed setBlock).
        int faces = ALL, targets = ALL;
        if (supplied.is(Blocks.SCULK_VEIN)) {
            faces = 0;
            for (int i = 0; i < ORDER.length; ++i) if (MultifaceBlock.hasDirection(supplied, ORDER[i])) faces |= 1 << i;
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
                if (spreader.grow(supplied, world, pos, ORDER[face], toward, postProcess).isPresent()) placed++;
                // A failed attempt can also invoke a shape callback or a nested write.
                blocked = 0;
                checked = false;
            }
        }
        return placed;
    }

    private static boolean blocked(ChunkRegion world, BlockPos pos, Direction toward) {
        var next = pos.offset(toward);
        var wall = world.getBlockState(next);
        boolean sculk = wall == Blocks.SCULK.getDefaultState();
        if (!sculk && wall != Blocks.STONE.getDefaultState() && wall != Blocks.DEEPSLATE.getDefaultState()
                && wall != Blocks.DIRT.getDefaultState()) return false;
        // SAME_PLANE targets the solid wall; WRAP_AROUND tests that same block's
        // opposite face. SAME_POSITION cannot attach to sculk or replace a solid origin.
        if (wall.isReplaceable() || !wall.isSideSolidFullSquare(world, next, toward.getOpposite())) return false;
        if (sculk) return true;
        var origin = world.getBlockState(pos);
        return (origin == Blocks.SCULK.getDefaultState() && !origin.isReplaceable())
                || (origin.is(Blocks.SCULK_VEIN) && MultifaceBlock.hasDirection(origin, toward));
    }
}
