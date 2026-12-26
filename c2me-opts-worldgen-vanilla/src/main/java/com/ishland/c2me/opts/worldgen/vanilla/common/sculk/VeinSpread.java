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
import net.minecraft.block.AirBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.MultifaceBlock;
import net.minecraft.block.MultifaceGrower;
import net.minecraft.block.SculkVeinBlock;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.ChunkRegion;

/**
 * Vanilla's "grow from one position in every direction" for sculk veins. Every failed attempt only reads
 * blocks, so the attempts are evaluated here against one snapshot of the 3x3x3 neighborhood, and vanilla
 * runs only the placement of an attempt that passed.
 */
public final class VeinSpread {
    private VeinSpread() {}
    // A replacement block may supply different placement rules.
    private static final boolean PLAIN = Blocks.SCULK_VEIN.getClass() == SculkVeinBlock.class
            && FeatureReads.PLAIN
            && WorldgenMixins.unmodified(MultifaceGrower.class, "<init>", "grow", "getGrowPos")
            & WorldgenMixins.unmodified(MultifaceGrower.LichenGrowChecker.class, "canGrow", "hasDirection",
            "getGrowTypes")
            // canGrowOn is answered by isSideSolidFullSquare where that is true.
            & WorldgenMixins.unmodified(SculkVeinBlock.class, "<init>", "getGrower", "getSamePositionOnlyGrower",
            "canGrowWithDirection", "canHaveDirection", "canGrowOn", "hasDirection")
            & WorldgenMixins.unmodified(BlockState.class, "isAir", "is", "isIn", "isReplaceable", "getFluidState",
            "getBlock", "isSideSolidFullSquare", "isSideSolid", "getSidesShape")
            & WorldgenMixins.unmodified(FluidState.class, "isStill", "isEmpty", "isEqualAndStill")
            & WorldgenMixins.unmodified(MultifaceGrower.GrowPos.class, Direction.class,
            MultifaceGrower.GrowType.class, MultifaceGrower.GrowType.SAME_POSITION.getClass(),
            MultifaceGrower.GrowType.SAME_PLANE.getClass(), MultifaceGrower.GrowType.WRAP_AROUND.getClass())
            & plainVeinChecker();

    private static boolean plainVeinChecker() {
        try {
            return WorldgenMixins.unmodified(SculkVeinBlock.class.getDeclaredClasses());
        } catch (LinkageError | TypeNotPresentException unavailable) {
            return false;
        }
    }

    private static final Direction[] ORDER = Direction.stream().toArray(Direction[]::new);
    private static final int ALL = (1 << ORDER.length) - 1;
    private static final int[] TANGENTS = tangents();
    private static final ThreadLocal<Slot> NEIGHBORHOODS = ThreadLocal.withInitial(Slot::new);

    private static int[] tangents() {
        var result = new int[ORDER.length];
        for (int i = 0; i < ORDER.length; i++) for (int j = 0; j < ORDER.length; j++) {
            if (ORDER[i].getAxis() != ORDER[j].getAxis()) result[i] |= 1 << j;
        }
        return result;
    }

    public static boolean supported(MultifaceGrower spreader, ChunkRegion level, BlockPos pos) {
        if (!PLAIN || pos.getClass() != BlockPos.class) return false;
        var vein = (SculkVeinBlock) Blocks.SCULK_VEIN;
        if (spreader != vein.getGrower() && spreader != vein.getSamePositionOnlyGrower()) return false;
        // Reading outside the write zone logs; leave those reads to vanilla.
        return level.isWithinSafeArea(pos.add(-1, 0, -1)) && level.isWithinSafeArea(pos.add(1, 0, 1));
    }

    public static long spread(MultifaceGrower spreader, ChunkRegion world, BlockPos pos,
                              BlockState supplied, boolean postProcess) {
        // Source eligibility uses the original argument throughout the whole grow call, unlike the
        // current block at pos (which may already have changed on a failed setBlock).
        int faces = ALL, targets = ALL;
        if (supplied.is(Blocks.SCULK_VEIN)) {
            faces = 0;
            for (int i = 0; i < ORDER.length; ++i) if (MultifaceBlock.hasDirection(supplied, ORDER[i])) faces |= 1 << i;
            targets &= ~faces;
        }
        boolean allTypes = spreader == ((SculkVeinBlock) Blocks.SCULK_VEIN).getGrower();
        Slot slot = NEIGHBORHOODS.get();
        Neighborhood around = slot.borrow();
        try {
            around.center(world, pos);
            long placed = 0;
            for (; faces != 0; faces &= faces - 1) {
                Direction face = ORDER[Integer.numberOfTrailingZeros(faces)];
                for (int pending = targets & TANGENTS[face.ordinal()]; pending != 0; pending &= pending - 1) {
                    Direction toward = ORDER[Integer.numberOfTrailingZeros(pending)];
                    MultifaceGrower.GrowPos grown = around.find(toward, face, allTypes);
                    if (grown == null) continue;
                    if (spreader.place(world, grown, postProcess).isPresent()) placed++;
                    // A failed placement can also run a shape callback that writes.
                    around.forget();
                }
            }
            return placed;
        } finally {
            slot.release(around);
        }
    }

    /** A shape callback may start a spread inside another one; each gets its own neighborhood. */
    private static final class Slot {
        private Neighborhood free, active;

        Neighborhood borrow() {
            Neighborhood around = free;
            free = null;
            if (around == null) around = new Neighborhood();
            around.outer = active;
            // The inner spread may write next to the outer one.
            if (active != null) active.forget();
            active = around;
            return around;
        }

        void release(Neighborhood around) {
            active = around.outer;
            around.outer = null;
            around.world = null;
            around.center = null;
            free = around;
        }
    }

    /** Lazily read blocks around one position; offsets are within one block on each axis. */
    private static final class Neighborhood {
        private final BlockState[] states = new BlockState[27];
        private final BlockPos.Mutable cursor = new BlockPos.Mutable();
        private Neighborhood outer;
        private ChunkRegion world;
        private BlockPos center;
        private int known;
        // Counts forget(), so that nothing seen before one is remembered after it.
        private int generation;
        // Directions the center itself refused; it is retried for every source face.
        private int refused;
        // Refused directions whose full block also rules out both other grow types.
        private int dead;

        void center(ChunkRegion world, BlockPos center) {
            this.world = world;
            this.center = center;
            forget();
        }

        void forget() {
            known = 0;
            refused = 0;
            dead = 0;
            generation++;
        }

        private BlockState read(int dx, int dy, int dz) {
            int index = dx * 9 + dy * 3 + dz + 13;
            if ((known & 1 << index) != 0) return states[index];
            BlockState state = world.getBlockState(cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz));
            states[index] = state;
            known |= 1 << index;
            return state;
        }

        /** The first of vanilla's grow positions from the center that accepts a vein. */
        MultifaceGrower.GrowPos find(Direction toward, Direction face, boolean allTypes) {
            int bit = 1 << toward.ordinal();
            if ((dead & bit) != 0) return null;
            int tx = toward.getOffsetX(), ty = toward.getOffsetY(), tz = toward.getOffsetZ();
            // Same position, facing toward.
            if ((refused & bit) == 0) {
                int seen = generation;
                if (accepts(0, 0, 0, toward)) return new MultifaceGrower.GrowPos(center, toward);
                if (seen == generation) refused |= bit;
                // A full block that takes no vein can neither be grown into nor turned around, from any face.
                BlockState next = read(tx, ty, tz);
                if (!takesVein(next)
                        && next.isSideSolidFullSquare(world, center.add(tx, ty, tz), toward.getOpposite())) {
                    if (seen == generation) dead |= bit;
                    return null;
                }
            }
            if (!allTypes) return null;
            // Same plane: one step toward, same face.
            if (accepts(tx, ty, tz, face)) return new MultifaceGrower.GrowPos(center.add(tx, ty, tz), face);
            // Wrap around the edge of the face's support, unless the block toward blocks the turn.
            int x = tx + face.getOffsetX(), y = ty + face.getOffsetY(), z = tz + face.getOffsetZ();
            Direction back = toward.getOpposite();
            if (!accepts(x, y, z, back)) return null;
            BlockState corner = read(tx, ty, tz);
            if (corner.isSideSolidFullSquare(world, center.add(tx, ty, tz), back)) return null;
            return new MultifaceGrower.GrowPos(center.add(x, y, z), back);
        }

        // SculkVeinGrowChecker.canGrow and MultifaceBlock.canGrowWithDirection, cheapest rejections first.
        private static boolean takesVein(BlockState state) {
            FluidState fluid = state.getFluidState();
            if (!(state.isReplaceable() || state.isAir() || state.is(Blocks.SCULK_VEIN)
                    || state.is(Blocks.WATER) && fluid.isStill())) return false;
            return (fluid.isEmpty() || fluid.isEqualAndStill(Fluids.WATER)) && !state.isIn(BlockTags.FIRE);
        }

        private boolean accepts(int dx, int dy, int dz, Direction face) {
            BlockState state = read(dx, dy, dz);
            if (!takesVein(state) || state.is(Blocks.SCULK_VEIN) && MultifaceBlock.hasDirection(state, face)) return false;
            int sx = dx + face.getOffsetX(), sy = dy + face.getOffsetY(), sz = dz + face.getOffsetZ();
            BlockState support = read(sx, sy, sz);
            // Plain air has no faces to grow on.
            if (support.getBlock().getClass() == AirBlock.class || support.is(Blocks.SCULK)
                    || support.is(Blocks.SCULK_CATALYST) || support.is(Blocks.MOVING_PISTON)) return false;
            BlockPos at = center.add(sx, sy, sz);
            // The cached side test is the first half of canGrowOn and settles solid supports.
            return support.isSideSolidFullSquare(world, at, face.getOpposite())
                    || MultifaceBlock.canGrowOn(world, face, at, support);
        }
    }
}
