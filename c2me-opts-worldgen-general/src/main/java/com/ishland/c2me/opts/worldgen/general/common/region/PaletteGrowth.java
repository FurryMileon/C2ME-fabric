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
import net.minecraft.util.collection.Int2ObjectBiMap;
import net.minecraft.util.collection.PackedIntegerArray;
import net.minecraft.util.collection.PaletteStorage;
import net.minecraft.world.chunk.ArrayPalette;
import net.minecraft.world.chunk.BiMapPalette;
import net.minecraft.world.chunk.Palette;
import net.minecraft.world.chunk.PaletteResizeListener;
import net.minecraft.world.chunk.PalettedContainer;

/** Copy a full four-bit block palette into a new five-bit one before onResize publishes it. */
public final class PaletteGrowth {
    private static final boolean PLAIN = WorldgenMixins.unmodified(PalettedContainer.class, "onResize", "getCompatibleData")
            & WorldgenMixins.unmodified(PalettedContainer.Data.class, ArrayPalette.class, BiMapPalette.class,
            Int2ObjectBiMap.class, PackedIntegerArray.class, Palette.class, PaletteStorage.class, PaletteResizeListener.class);

    private PaletteGrowth() {}

    public static <T> boolean copy(PalettedContainer.Data<T> destination, Palette<T> source, PaletteStorage storage) {
        if (!PLAIN || !SectionData.local(source) || storage.getClass() != PackedIntegerArray.class
                || destination.storage().getClass() != PackedIntegerArray.class
                || storage.getElementBits() != 4 || destination.storage().getElementBits() != 5
                || storage.getSize() != 4096 || destination.storage().getSize() != 4096) return false;
        Palette<T> target = destination.palette();
        if ((target.getClass() != BiMapPalette.class && target.getClass() != SectionData.LITHIUM_HASH)
                || target.getSize() != 0) return false;
        // Lithium inserts the triggering value before onResize. Its id (16) cannot
        // occur in the four-bit source; onResize adds it after importing the cells.
        if (source.getSize() != (source.getClass() == SectionData.LITHIUM_HASH ? 17 : 16)) return false;

        // Data.importFrom orders entries by first occurrence, skipping unused ids and coalescing identical
        // entries. At most sixteen ids can be assigned, so the entire remapping table fits in one long.
        PaletteResizeListener<T> resize = PaletteResizeListener.throwing();
        long[] output = destination.storage().getData();
        long mapping = 0, packed = 0;
        int seen = 0, out = 0, shift = 0;
        for (long word : storage.getData()) {
            for (int i = 0; i < 16; i++, word >>>= 4) {
                int id = (int) word & 15;
                if ((seen & (1 << id)) == 0) {
                    int index = target.index(source.get(id), resize);
                    mapping |= (long) index << (id * 4);
                    seen |= 1 << id;
                }
                packed |= ((mapping >>> (id * 4)) & 15) << shift;
                shift += 5;
                if (shift == 60) {
                    output[out++] = packed;
                    shift = 0;
                    packed = 0;
                }
            }
        }
        // The final word contains the remaining four cells, with zero padding as in the new storage.
        output[out] = packed;
        return true;
    }
}
