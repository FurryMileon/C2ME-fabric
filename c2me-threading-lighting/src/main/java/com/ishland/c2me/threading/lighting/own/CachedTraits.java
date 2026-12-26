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
 */

package com.ishland.c2me.threading.lighting.own;

/** Block data that keeps the traits read from it, for the chunks around it that are lit later. */
public interface CachedTraits {
    Object c2me$lightTraits();

    void c2me$lightTraits(Object traits);

    /**
     * Where light may have changed since a version was taken, a bit for each 4x4x4 blocks, at
     * {@code y / 4 << 4 | z / 4 << 2 | x / 4}.
     */
    long c2me$changedCells(int version);
}
