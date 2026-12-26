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

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.util.math.Vec3i;

import java.util.ArrayDeque;

/** A reused copy of the neighbour offsets of a sculk cursor step. */
public final class SpareOffsets extends ObjectArrayList<Vec3i> {

    // A search keeps its list until it returns: a callback during it may start another search. A search that
    // throws never returns its list, and the next one makes a new one.
    private static final ThreadLocal<ArrayDeque<SpareOffsets>> SPARE = ThreadLocal.withInitial(ArrayDeque::new);

    public static SpareOffsets copyOf(ObjectArrayList<Vec3i> offsets) {
        SpareOffsets copy = SPARE.get().pollLast();
        if (copy == null) copy = new SpareOffsets();
        final int size = offsets.size();
        if (copy.size() != size) copy.size(size);
        for (int i = 0; i < size; i++) copy.set(i, offsets.get(i));
        return copy;
    }

    public void release() {
        SPARE.get().addLast(this);
    }

}
