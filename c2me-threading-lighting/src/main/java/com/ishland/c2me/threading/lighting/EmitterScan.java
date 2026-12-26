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

package com.ishland.c2me.threading.lighting;

import net.minecraft.block.BlockState;
import net.minecraft.util.collection.PackedIntegerArray;
import net.minecraft.util.collection.PaletteStorage;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.AbortableBlockConsumer;
import net.minecraft.world.chunk.Palette;

import java.util.function.Predicate;

/** Marks the light source search, whose predicate depends on the block state alone. */
public record EmitterScan(Predicate<BlockState> predicate) implements Predicate<BlockState> {
    @Override
    public boolean test(BlockState state) {
        return this.predicate.test(state);
    }

    /**
     * BlockQueries.iterateOverSectionBlocks over a whole section, testing once per run of equal
     * palette ids. Storage order is the same y, z, x order.
     */
    public boolean iterate(Palette<BlockState> palette, PaletteStorage storage, BlockPos origin,
                           AbortableBlockConsumer consumer) {
        final long[] words = storage instanceof PackedIntegerArray ? storage.getData() : null;
        final int bits = storage.getElementBits();
        final int perWord = words == null ? 4096 : 64 / bits;
        final long mask = (1L << bits) - 1;
        final BlockPos.Mutable pos = new BlockPos.Mutable();
        int lastId = -1;
        BlockState state = null;
        boolean matches = false;
        long word = 0;
        for (int index = 0; index < 4096; index++) {
            if (words != null && index % perWord == 0) word = words[index / perWord];
            final int id = (int) (word & mask);
            word >>>= bits;
            if (id != lastId) {
                lastId = id;
                state = palette.get(id);
                matches = this.predicate.test(state);
                if (!matches && words == null) return false;
            }
            if (matches) {
                pos.set(origin, index & 15, index >> 8, index >> 4 & 15);
                if (consumer.accept(pos, state).shouldAbort()) return true;
            }
        }
        return false;
    }
}
