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

/** Implemented by GenerationBiomeView while a native kernel is available to it. */
public interface INativeBiomeView {

    /**
     * Upscale six layers from the 6 x 6 x height noise grid, starting at first (including the margin).
     * Writes the winning palette indices in section storage order and their noise ids in palette order.
     * Returns the palette size, or zero if no kernel is available.
     */
    int c2me$fiddleSection(byte[] cells, int height, int first, long seed, int x, int y, int z,
                            double[] jitters, byte[] section, int[] palette);

}
