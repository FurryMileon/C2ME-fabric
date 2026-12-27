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

/** Optional density scans and aquifer ranks, without computing any fluid states. */
public interface INativeAquiferColumn {

    /** Number of trailing densities proved non-positive. Zero leaves the Java loop unchanged. */
    int c2me$airSuffix(float[] densities, int offset, int count);

    /** Set a bit for each density that is not strictly positive, or return false without writing. */
    boolean c2me$openings(float[] densities, int offset, int count, long[] masks);

    /** Returns four ranks, each with twelve heights and four padding lanes, or false without writing. */
    boolean c2me$rankColumn(short[] positions, int[] out, int base, int width, int stride, int bx, int bz);
}
