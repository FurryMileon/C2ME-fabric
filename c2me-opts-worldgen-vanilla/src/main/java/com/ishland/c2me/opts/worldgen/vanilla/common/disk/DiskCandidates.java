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

package com.ishland.c2me.opts.worldgen.vanilla.common.disk;

import com.google.common.collect.AbstractIterator;
import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.common.region.FeatureReads;
import com.ishland.c2me.opts.worldgen.general.common.region.RegionView;
import com.ishland.c2me.opts.worldgen.general.common.region.SectionData;
import com.ishland.c2me.opts.worldgen.vanilla.mixin.disk.DiskTargetAccess;
import com.ishland.c2me.opts.worldgen.vanilla.mixin.snow.OffsetPredicateAccess;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.AirBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.util.collection.PackedIntegerArray;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3i;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.chunk.ArrayPalette;
import net.minecraft.world.chunk.PaletteProvider;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.gen.blockpredicate.BlockPredicate;
import net.minecraft.world.gen.blockpredicate.MatchingBlocksBlockPredicate;
import net.minecraft.world.gen.blockpredicate.OffsetPredicate;
import net.minecraft.world.gen.feature.DiskFeature;

import java.util.Iterator;

/** Elides empty columns only; the original placeBlock still handles every possible hit. */
public final class DiskCandidates extends AbstractIterator<BlockPos> implements Iterable<BlockPos> {
    private static final boolean PLAIN = plain();
    private static final ClassValue<Boolean> STOCK_HOLDER = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod(FabricLoader.getInstance().isDevelopmentEnvironment() ? "getRegistryEntry" : "builtInRegistryHolder").getDeclaringClass() == Block.class;
            } catch (NoSuchMethodException | LinkageError | SecurityException unavailable) {
                return false;
            }
        }
    };

    private static final long SCALAR = -1L;

    private final RegionView region;
    private final RegistryEntry<?> first, second;
    private final int centerX, centerY, centerZ, radius, bottom, top;
    private final BlockPos.Mutable cursor = new BlockPos.Mutable();
    private int row = -1, rowEnd = -1, segmentEnd = -1;
    private int x, z;
    private ProtoChunk chunk;

    private DiskCandidates(RegionView region, RegistryEntry<?> first, RegistryEntry<?> second, BlockPos center,
                           int radius, int bottom, int top) {
        this.region = region;
        this.first = first;
        this.second = second;
        this.centerX = center.getX();
        this.centerY = center.getY();
        this.centerZ = center.getZ();
        this.radius = radius;
        this.bottom = bottom;
        this.top = top;
    }

    public static Iterable<BlockPos> create(StructureWorldAccess level, BlockPos center, BlockPos min, BlockPos max,
                                            BlockPredicate target, int halfHeight) {
        if (!PLAIN || level == null || level.getClass() != ChunkRegion.class || !(level instanceof RegionView view)
                || center.getClass() != BlockPos.class || halfHeight < 0 || halfHeight > 4
                || !(target instanceof MatchingBlocksBlockPredicate) || target.getClass() != MatchingBlocksBlockPredicate.class)
            return null;

        var offset = ((OffsetPredicateAccess) target).c2me$snowOffset();
        if (offset == null || offset.getClass() != Vec3i.class || (offset.getX() | offset.getY() | offset.getZ()) != 0)
            return null;
        var targets = ((DiskTargetAccess) target).c2me$targets();
        if (targets == null || targets.getClass() != RegistryEntryList.Direct.class || targets.size() != 2) return null;
        RegistryEntry<?> first = targets.get(0), second = targets.get(1);
        // Direct takes an immutable list; Reference uses identity for set membership. Named sets stay vanilla.
        if (first.getClass() != RegistryEntry.Reference.class || second.getClass() != RegistryEntry.Reference.class
                || Blocks.AIR.getClass() != AirBlock.class) return null;
        var air = plainHolder(Blocks.AIR.getDefaultState());
        if (air == null || first == air || second == air) return null;

        int x = center.getX(), z = center.getZ();
        long radius = (long) x - min.getX();
        if (radius < 0 || radius > DiskRows.MAX_RADIUS || (long) x + radius != max.getX()
                || max.getX() == Integer.MAX_VALUE || (long) z - radius != min.getZ()
                || (long) z + radius != max.getZ()) return null;

        int bottom = center.getY() - halfHeight, top = center.getY() + halfHeight;
        var world = (ChunkRegion) level;
        if (bottom == Integer.MIN_VALUE || top < bottom || world.isOutOfHeightLimit(bottom)
                || world.isOutOfHeightLimit(top) || !world.isWithinSafeArea(min) || !world.isWithinSafeArea(max))
            return null;
        return new DiskCandidates(view, first, second, center, (int) radius, bottom, top);
    }

    @Override public Iterator<BlockPos> iterator() { return this; } // DiskFeature consumes it once.

    @Override protected BlockPos computeNext() {
        while (true) {
            // After yielding a possible hit, nothing from the row mask survives. The provider and
            // vanilla writes may change any future state before the next request, even in this row.
            while (x <= segmentEnd) {
                int nextX = x++;
                if (chunk == null || mayMatch(nextX & 15, z & 15)) return cursor.set(nextX, centerY, z);
            }
            if (x > rowEnd) {
                if (++row > 2 * radius) return endOfData();
                int dz = row - radius;
                int width = DiskRows.halfWidth(radius, dz);
                z = centerZ + dz;
                x = centerX - width;
                rowEnd = centerX + width;
            }
            segmentEnd = Math.min(rowEnd, x | 15);
            chunk = region.c2me$featureChunk(x >> 4, z >> 4);
            if (chunk != null && (chunk.isOutOfHeightLimit(bottom) || chunk.isOutOfHeightLimit(top))) chunk = null;
            if (chunk == null || segmentEnd - x < 2) continue;

            long hit = firstPackedColumn(x & 15, segmentEnd & 15, z & 15);
            if (hit == 0) {
                x = segmentEnd + 1;
            } else if (hit != SCALAR) {
                int nextX = (x & ~15) + DiskRows.firstColumn(hit);
                x = nextX + 1;
                return cursor.set(nextX, centerY, z);
            }
        }
    }

    private boolean mayMatch(int localX, int localZ) {
        for (int y = top; y >= bottom;) {
            var section = chunk.getSection(chunk.getSectionIndex(y));
            if (!SectionData.plain(section)) return true;
            int lastY = Math.max(bottom, y & ~15);
            if (!section.isEmpty()) {
                for (; y >= lastY; y--) {
                    var state = section.getBlockState(localX, y & 15, localZ);
                    if (state == null || mayMatch(state)) return true;
                }
            } else {
                y = lastY - 1;
            }
        }
        return false;
    }

    private long firstPackedColumn(int fromX, int toX, int localZ) {
        long earlier = DiskRows.columns(fromX, toX);
        long first = 0;
        for (int y = top; y >= bottom;) {
            var section = chunk.getSection(chunk.getSectionIndex(y));
            if (section == null || !FeatureReads.plainSection(section)) return SCALAR;
            int lastY = Math.max(bottom, y & ~15);
            if (section.isEmpty()) {
                y = lastY - 1;
                continue;
            }
            var data = SectionData.snapshot(section.getBlockStateContainer());
            if (data == null || !(data.palette() instanceof ArrayPalette<?> palette) || palette.getClass() != ArrayPalette.class
                    || !(data.storage() instanceof PackedIntegerArray storage) || storage.getClass() != PackedIntegerArray.class
                    || storage.getElementBits() != 4 || storage.getSize() != 4096) return SCALAR;
            int size = palette.getSize();
            if (size < 1 || size > 16) return SCALAR;
            int ids = 0;
            for (int id = 0; id < size; id++) {
                if (!(palette.get(id) instanceof BlockState state) || mayMatch(state)) ids |= 1 << id;
            }
            long[] words = storage.getData();
            for (; y >= lastY; y--) {
                // Strategy.getIndex puts X in the low four bits; 16 four-bit IDs fill one word.
                long hits = DiskRows.candidates(words[((y & 15) << 4) | localZ], ids, size) & earlier;
                if (hits != 0) {
                    first = Long.lowestOneBit(hits);
                    earlier &= first - 1;
                    if (earlier == 0) return first;
                }
            }
        }
        return first;
    }

    private boolean mayMatch(BlockState state) {
        var holder = plainHolder(state);
        return holder == null || holder == first || holder == second;
    }

    private static RegistryEntry.Reference<?> plainHolder(BlockState state) {
        if (state.getClass() != BlockState.class) return null;
        // Do not call a mod block's holder override during speculative reads of its palette entry.
        Block block = state.getBlock();
        if (block.getClass() != Block.class && !STOCK_HOLDER.get(block.getClass())) return null;
        var holder = state.getRegistryEntry();
        return holder instanceof RegistryEntry.Reference<?> reference && reference.getClass() == RegistryEntry.Reference.class
                ? reference : null;
    }

    private static boolean plain() {
        try {
            return FeatureReads.PLAIN
                    && WorldgenMixins.unmodified(DiskFeature.class, "generate", "placeBlock")
                    && WorldgenMixins.unmodified(BlockPredicate.class, OffsetPredicate.class,
                    MatchingBlocksBlockPredicate.class, RegistryEntryList.Direct.class, RegistryEntryList.Direct.class.getSuperclass())
                    && WorldgenMixins.unmodified(BlockPos.class.getNestMembers())
                    && WorldgenMixins.unmodified(PaletteProvider.class.getNestMembers());
        } catch (LinkageError | TypeNotPresentException unavailable) {
            return false;
        }
    }

}
