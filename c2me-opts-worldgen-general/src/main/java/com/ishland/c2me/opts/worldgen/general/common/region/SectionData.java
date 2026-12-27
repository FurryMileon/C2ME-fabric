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
import com.ishland.c2me.opts.worldgen.general.mixin.region.BlockPaletteAccess;
import net.minecraft.util.collection.EmptyPaletteStorage;
import net.minecraft.util.collection.PackedIntegerArray;
import net.minecraft.util.collection.PaletteStorage;
import net.minecraft.world.chunk.ArrayPalette;
import net.minecraft.world.chunk.BiMapPalette;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.Palette;
import net.minecraft.world.chunk.PaletteProvider;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.SingularPalette;

/** A short-lived snapshot of the pair installed by one palette resize. Never retain it over a write. */
public final class SectionData {
    private SectionData() {}
    private static final boolean PLAIN = WorldgenMixins.unmodified(PalettedContainer.Data.class, Palette.class, PaletteStorage.class)
            && WorldgenMixins.unmodified(PaletteProvider.class.getNestMembers());

    static final Class<?> LITHIUM_HASH = lithiumHash();

    private static Class<?> lithiumHash() {
        try {
            Class<?> type = Class.forName("net.caffeinemc.mods.lithium.common.world.chunk.LithiumHashPalette",
                    false, SectionData.class.getClassLoader());
            return WorldgenMixins.unmodifiedIncludingAdditions(type) ? type : null;
        } catch (ClassNotFoundException | LinkageError unavailable) {
            return null;
        }
    }

    /** Local identity palette with stable dense ids; never a global registry palette. */
    public static boolean local(Palette<?> palette) {
        return palette.getClass() == ArrayPalette.class || palette.getClass() == LITHIUM_HASH;
    }

    /** Only for a local four-bit palette. Lithium inserts the overflowing entry BEFORE
     * asking for a resize, so never try a speculative insertion on a full hash palette. */
    public static <T> int index4(Palette<T> palette, T value) {
        if (palette.getClass() == LITHIUM_HASH && palette.getSize() >= 16) return -1;
        return palette.index(value, (bits, added) -> -1);
    }

    public static PalettedContainer.Data<?> snapshot(PalettedContainer<?> states) {
        return PLAIN && states.getClass() == PalettedContainer.class ? ((BlockPaletteAccess) states).c2me$blockData() : null;
    }

    public static boolean plain(ChunkSection section) {
        if (section == null || !FeatureReads.plainSection(section)) return false;
        var data = snapshot(section.getBlockStateContainer());
        if (data == null) return false;
        Class<?> palette = data.palette().getClass();
        Class<?> storage = data.storage().getClass();
        return storage == EmptyPaletteStorage.class && palette == SingularPalette.class
                || storage == PackedIntegerArray.class && (local(data.palette()) || palette == BiMapPalette.class);
    }
}
