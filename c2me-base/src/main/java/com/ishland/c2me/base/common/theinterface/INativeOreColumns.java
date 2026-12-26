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

package com.ishland.c2me.base.common.theinterface;

/** Optional acceleration for computing ore-vein column envelopes. */
public interface INativeOreColumns {
    long UNAVAILABLE = Long.MIN_VALUE;

    boolean c2me$hasOreColumns();

    /** Packs minimum Y above maximum Y in the result, or returns UNAVAILABLE without writing. */
    long c2me$oreColumns(double[] spheres, int[] low, int[] high,
                         int size, int lowest, int highest, int x, int z, int width);
}
