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

import net.minecraft.block.BlockState;
import net.minecraft.util.collection.PackedIntegerArray;
import net.minecraft.world.chunk.ArrayPalette;
import net.minecraft.world.chunk.ChunkSection;

public final class NibbleRead {
    private NibbleRead() {}

    /** Called only by the proven nonempty nearby section path, with local 0–15 coordinates. */
    public static BlockState read(ChunkSection section, int x, int y, int z) {
        var data = SectionData.snapshot(section.getBlockStateContainer());
        if (data != null && data.storage() instanceof PackedIntegerArray bits && bits.getClass() == PackedIntegerArray.class
                && bits.getElementBits() == 4 && bits.getSize() == 4096 && data.palette() instanceof ArrayPalette<?> palette
                && palette.getClass() == ArrayPalette.class && blockStrategy(section)) {
            int id = (int) (bits.getData()[(y << 4) | z] >>> (x << 2)) & 15;
            return (BlockState) palette.get(id);
        }
        return section.getBlockState(x, y, z);
    }

    private static boolean blockStrategy(ChunkSection section) {
        return FeatureReads.plainSection(section);
    }
}
