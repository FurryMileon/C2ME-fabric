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

package com.ishland.c2me.opts.worldgen.general.common.region;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.collection.EmptyPaletteStorage;
import net.minecraft.util.collection.PackedIntegerArray;
import net.minecraft.util.collection.PaletteStorage;
import net.minecraft.world.Heightmap;
import net.minecraft.world.chunk.ArrayPalette;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.Palette;
import net.minecraft.world.chunk.PaletteProvider;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.ProtoChunk;

import java.util.Arrays;
import java.util.Set;

/**
 * Heightmap.populateHeightmaps a section layer at a time: each predicate is tested once per palette
 * entry instead of once per block and column.
 */
public final class HeightmapPopulation {
    private HeightmapPopulation() {}

    // Predicates are asked once per palette entry and reads do not go through the chunk.
    private static final boolean PLAIN = WorldgenMixins.unmodified(Heightmap.class, "populateHeightmaps", "<clinit>")
            & WorldgenMixins.unmodified(Heightmap.Type.class, "getBlockPredicate", "<clinit>")
            & WorldgenMixins.unmodified(ProtoChunk.class, "getBlockState", "getHeightmap", "getSection",
            "getSectionArray", "getHighestNonEmptySection", "getHighestNonEmptySectionYOffset", "sectionIndexToCoord",
            "getSectionIndex", "isOutOfHeightLimit", "getBottomY", "getHeight")
            & WorldgenMixins.unmodified(ChunkSection.class, "getBlockState", "getBlockStateContainer", "isEmpty")
            & WorldgenMixins.unmodified(PalettedContainer.class, "get")
            & WorldgenMixins.unmodified(PaletteProvider.class, "computeIndex")
            & WorldgenMixins.unmodified(BlockState.class, "is", "isIn", "isAir", "getFluidState");
    private static final boolean PLAIN_ROWS = WorldgenMixins.unmodified(ArrayPalette.class, PackedIntegerArray.class)
            && WorldgenMixins.unmodified(Heightmap.class, "set");
    private static final int TESTED = 1 << 7;

    public static boolean populate(Chunk chunk, Set<Heightmap.Type> types) {
        if (!PLAIN || chunk.getClass() != ProtoChunk.class || types.size() > 7) return false;
        final Heightmap[] heightmaps = new Heightmap[types.size()];
        int count = 0;
        boolean scanRows = PLAIN_ROWS;
        for (Heightmap.Type type : types) {
            Heightmap map = chunk.getHeightmap(type);
            if (map.getClass() != Heightmap.class) scanRows = false;
            heightmaps[count++] = map;
        }

        final byte[] remaining = new byte[256]; // per column: heightmaps still looking for their block
        Arrays.fill(remaining, (byte) ((1 << count) - 1));
        int columns = 256;
        final ChunkSection[] sections = chunk.getSectionArray();
        for (int s = chunk.getHighestNonEmptySection(); s >= 0 && columns != 0; s--) {
            final ChunkSection section = sections[s];
            if (section.isEmpty()) continue;
            if (section.getClass() != ChunkSection.class
                    || section.getBlockStateContainer().getClass() != PalettedContainer.class) return false;
            final var data = section.getBlockStateContainer().data;
            final PaletteStorage storage = data.storage();
            if (storage.getClass() != PackedIntegerArray.class && storage.getClass() != EmptyPaletteStorage.class) {
                return false;
            }
            @SuppressWarnings("unchecked")
            final Palette<BlockState> palette = (Palette<BlockState>) data.palette();
            final byte[] masks = new byte[1 << storage.getElementBits()];
            final int bottom = chunk.sectionIndexToCoord(s) << 4;
            if (scanRows && storage.getElementBits() == 4 && palette.getClass() == ArrayPalette.class
                    && palette.get(0).is(Blocks.AIR)) {
                columns -= scanColumns(heightmaps, remaining, palette, masks, storage.getData(), bottom);
                continue;
            }
            for (int y = 15; y >= 0 && columns != 0; y--) {
                for (int column = 0; column < 256; column++) {
                    final int wanted = remaining[column];
                    if (wanted == 0) continue;
                    final int id = storage.get(y << 8 | column);
                    int mask = masks[id];
                    if (mask == 0) masks[id] = (byte) (mask = TESTED | matching(heightmaps, palette.get(id)));
                    int found = mask & wanted;
                    if (found == 0) continue;
                    remaining[column] = (byte) (wanted & ~found);
                    if (wanted == found) columns--;
                    do {
                        heightmaps[Integer.numberOfTrailingZeros(found)].set(column & 15, column >> 4, bottom + y + 1);
                        found &= found - 1;
                    } while (found != 0);
                }
            }
        }
        return true;
    }

    // Four-bit storage packs an entire X row in one word. The 16 words for
    // a column are at a fixed stride; stop as soon as its last map is filled.
    private static int scanColumns(Heightmap[] heightmaps, byte[] remaining, Palette<BlockState> palette,
                                   byte[] masks, long[] rows, int bottom) {
        int finished = 0;
        for (int column = 0; column < 256; column++) {
            int wanted = remaining[column];
            if (wanted == 0) continue;
            int shift = (column & 15) << 2;
            for (int row = 240 + (column >> 4); row >= 0; row -= 16) {
                int id = (int) (rows[row] >>> shift) & 15;
                if (id == 0) continue;
                int mask = masks[id];
                if (mask == 0) masks[id] = (byte) (mask = TESTED | matching(heightmaps, palette.get(id)));
                int found = mask & wanted;
                if (found == 0) continue;
                wanted &= ~found;
                do {
                    heightmaps[Integer.numberOfTrailingZeros(found)].set(column & 15, column >> 4, bottom + (row >> 4) + 1);
                    found &= found - 1;
                } while (found != 0);
                if (wanted == 0) {
                    finished++;
                    break;
                }
            }
            remaining[column] = (byte) wanted;
        }
        return finished;
    }

    private static int matching(Heightmap[] heightmaps, BlockState state) {
        if (state.is(Blocks.AIR)) return 0;
        int mask = 0;
        for (int i = 0; i < heightmaps.length; i++) {
            if (heightmaps[i].blockPredicate.test(state)) mask |= 1 << i;
        }
        return mask;
    }
}
