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

package com.ishland.c2me.threading.lighting.own;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.util.collection.EmptyPaletteStorage;
import net.minecraft.util.collection.PackedIntegerArray;
import net.minecraft.util.collection.PaletteStorage;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.chunk.Palette;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.light.ChunkLightProvider;

import java.util.Arrays;

/**
 * What light needs to know about the blocks of one section, as sets of its 4096 positions. A set is 64 longs
 * with the block at x, y, z in bit {@code y << 8 | z << 4 | x}.
 */
final class SectionTraits {
    static final int WORDS = 64;
    private static final Direction[] DIRECTIONS = Direction.values();

    // Per block state: what is known, whether it stops light, whether its opacity is one that is not handled,
    // then six bits each for faces that are closed completely and in part, then the light it gives.
    private static final int KNOWN = 1;
    private static final int OPAQUE = 2;
    private static final int ODD = 4;
    private static final int FULL = 1 << 4;
    private static final int PARTIAL = 1 << 10;
    private static final int LUMINANCE = 16;
    private static volatile int[] states = new int[0];

    static final SectionTraits CLEAR = new SectionTraits(null, null, null, null, null, false);
    static final SectionTraits SOLID = new SectionTraits(null, filled(), null, null, null, false);

    final PalettedContainer<BlockState> blocks; // only where a face closes in part
    final long[] opaque; // null if nothing stops light
    final long[][] full; // by direction; null if no face is closed
    final long[][] partial;
    final int[] emitters; // position << 4 | level, or null
    final boolean unsupported;

    private SectionTraits(PalettedContainer<BlockState> blocks, long[] opaque, long[][] full, long[][] partial, int[] emitters,
                          boolean unsupported) {
        this.blocks = blocks;
        this.opaque = opaque;
        this.full = full;
        this.partial = partial;
        this.emitters = emitters;
        this.unsupported = unsupported;
    }

    private static long[] filled() {
        final long[] set = new long[WORDS];
        Arrays.fill(set, -1L);
        return set;
    }

    // Does not ask the section whether it is empty: its counts are wrong for a moment during a write.
    static SectionTraits of(PalettedContainer<BlockState> container) {
        final var data = container.data;
        final PaletteStorage storage = data.storage();
        @SuppressWarnings("unchecked")
        final Palette<BlockState> palette = (Palette<BlockState>) data.palette();
        int[] ids = new int[Math.min(palette.getSize(), 256)];
        // The ids of blocks that are clear and of blocks that stop light and have nothing else to them, as bits.
        long clear = 0;
        long solid = 0;
        int all = -1;
        int any = 0;
        for (int id = 0; id < ids.length; id++) {
            final int traits = ids[id] = classify(palette.get(id));
            all &= traits;
            any |= traits;
            if (id < 64 && traits == KNOWN) clear |= 1L << id;
            if (id < 64 && traits == (KNOWN | OPAQUE)) solid |= 1L << id;
        }
        if (palette.getSize() <= ids.length) {
            if (any == KNOWN) return CLEAR;
            if (any == (KNOWN | OPAQUE) && all == any) return SOLID;
        }

        // The words are read in vanilla's layout.
        if (storage.getClass() != PackedIntegerArray.class && storage.getClass() != EmptyPaletteStorage.class) {
            return new SectionTraits(null, null, null, null, null, true);
        }
        final long[] opaque = new long[WORDS];
        // Positions with any other block, handled one by one.
        final long[] special = new long[WORDS];
        // Read the packed words directly: get(int) costs more than the rest of this.
        final long[] words = storage.getData();
        final int bits = storage.getElementBits();
        final int perWord = words.length == 0 ? 4096 : 64 / bits;
        final long mask = (1L << bits) - 1;
        final long wide = bits > 6 ? -1L : 0; // an id above 63 cannot be looked up in the bit sets
        int position = 0;
        if (bits == 4) {
            // Sixteen ids in every word and both sets from one shift: stops in the low half, other blocks in
            // the high half.
            final int lookup = (int) (solid & 0xFFFF | (~(solid | clear) & 0xFFFF) << 16);
            for (int next = 0; next < 256; next++) {
                long packed = words[next];
                int found = 0;
                for (int i = 0; i < 16; i++, packed >>>= 4) {
                    found |= (lookup >>> (int) (packed & 15) & 0x10001) << i;
                }
                opaque[next >>> 2] |= (long) (found & 0xFFFF) << (next << 4);
                special[next >>> 2] |= (long) (found >>> 16) << (next << 4);
            }
            position = 4096;
        }
        for (int next = 0; position < 4096; next++) {
            long packed = words.length == 0 ? 0 : words[next];
            for (int end = Math.min(position + perWord, 4096); position < end; position++, packed >>>= bits) {
                final long id = packed & mask;
                final long high = (id >>> 6 | -(id >>> 6)) >> 63 & wide; // all ones if id >= 64
                final long stops = solid >>> id & ~high & 1;
                final long passes = clear >>> id & ~high & 1;
                opaque[position >>> 6] |= stops << position;
                special[position >>> 6] |= ((stops | passes) ^ 1) << position;
            }
        }
        long stopping = 0;
        for (long word : opaque) stopping |= word;
        long[][] full = null;
        long[][] partial = null;
        int[] emitters = null;
        int emitting = 0;
        boolean unsupported = false;
        for (int word = 0; word < WORDS; word++) {
            for (long left = special[word]; left != 0; left &= left - 1) {
                position = word << 6 | Long.numberOfTrailingZeros(left);
                final int id = storage.get(position);
                int traits = id < ids.length ? ids[id] : 0;
                if (traits == 0) {
                    traits = classify(palette.get(id));
                    if (id >= ids.length) ids = Arrays.copyOf(ids, Integer.highestOneBit(id) << 1);
                    ids[id] = traits;
                }
                if (traits == KNOWN) continue;
                final long bit = 1L << position;
                if ((traits & OPAQUE) != 0) {
                    opaque[word] |= bit;
                    stopping |= bit;
                }
                unsupported |= (traits & ODD) != 0;
                if ((traits & 63 * FULL) != 0) {
                    if (full == null) full = new long[6][WORDS];
                    for (int d = 0; d < 6; d++) if ((traits & FULL << d) != 0) full[d][word] |= bit;
                }
                if ((traits & 63 * PARTIAL) != 0) {
                    if (partial == null) partial = new long[6][WORDS];
                    for (int d = 0; d < 6; d++) if ((traits & PARTIAL << d) != 0) partial[d][word] |= bit;
                }
                if (traits >>> LUMINANCE != 0) {
                    if (emitters == null) emitters = new int[16];
                    else if (emitting == emitters.length) emitters = Arrays.copyOf(emitters, emitting * 2);
                    emitters[emitting++] = position << 4 | traits >>> LUMINANCE;
                }
            }
        }
        if (emitters != null) emitters = Arrays.copyOf(emitters, emitting);
        return new SectionTraits(partial != null ? container : null, stopping != 0 ? opaque : null, full, partial,
                emitters, unsupported);
    }

    private static int classify(BlockState state) {
        final int id = Block.getRawIdFromState(state);
        int[] known = states;
        if (id < known.length && known[id] != 0) return known[id];
        int traits = KNOWN;
        final int opacity = state.getOpacity();
        if (opacity >= 15) traits |= OPAQUE;
        else if (opacity > 1) traits |= ODD;
        for (int d = 0; d < 6; d++) {
            final VoxelShape face = ChunkLightProvider.getOpaqueShape(state, DIRECTIONS[d]);
            if (face.isEmpty()) continue;
            traits |= VoxelShapes.unionCoversFullCube(face, VoxelShapes.empty()) ? FULL << d : PARTIAL << d;
        }
        traits |= state.getLuminance() << LUMINANCE;
        synchronized (SectionTraits.class) {
            known = states;
            if (id >= known.length) known = Arrays.copyOf(known, Math.max(id + 1, Block.STATE_IDS.size()));
            known[id] = traits;
            states = known;
        }
        return traits;
    }
}
