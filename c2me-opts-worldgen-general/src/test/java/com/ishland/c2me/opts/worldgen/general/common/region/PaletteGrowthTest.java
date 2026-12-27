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

import net.minecraft.util.collection.IdList;
import net.minecraft.util.collection.PackedIntegerArray;
import net.minecraft.world.chunk.ArrayPalette;
import net.minecraft.world.chunk.BiMapPalette;
import net.minecraft.world.chunk.PaletteProvider;
import net.minecraft.world.chunk.PalettedContainer;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaletteGrowthTest {
    @Test
    void preserveFirstUseOrderIncludingAFirstUseInThePartialWord() {
        var entries = new ArrayList<>();
        var ids = new IdList<>(32);
        for (int i = 0; i < 32; i++) {
            Object value = new Object();
            ids.add(value);
            if (i < 16) entries.add(value);
        }
        var config = new PalettedContainer<>(entries.getFirst(), PaletteProvider.forBlockStates(ids), 5).data.configuration();
        for (boolean duplicate : new boolean[]{false, true}) {
            if (duplicate) entries.set(10, entries.get(8));
            var source = ArrayPalette.create(4, entries);
            var bits = new PackedIntegerArray(4, 4096);
            for (int i = 0; i < 4095; i++) bits.set(i, 15 - i % (duplicate ? 11 : 15));
            bits.set(4095, 0);
            var vanilla = new PalettedContainer.Data<>(config, new PackedIntegerArray(5, 4096), new BiMapPalette<>(5));
            var grown = new PalettedContainer.Data<>(config, new PackedIntegerArray(5, 4096), new BiMapPalette<>(5));
            vanilla.importFrom(source, bits);
            assertTrue(PaletteGrowth.copy(grown, source, bits));
            assertEquals(vanilla.palette().getSize(), grown.palette().getSize());
            for (int i = 0; i < vanilla.palette().getSize(); i++) assertSame(vanilla.palette().get(i), grown.palette().get(i));
            assertArrayEquals(vanilla.storage().getData(), grown.storage().getData());
        }
    }
}
