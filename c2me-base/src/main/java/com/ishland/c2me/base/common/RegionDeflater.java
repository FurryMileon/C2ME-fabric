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

package com.ishland.c2me.base.common;

import java.util.function.Supplier;

/** Optional service for the DEFLATE region format. One lease, one writer. */
public abstract class RegionDeflater implements AutoCloseable {
    public static volatile Supplier<RegionDeflater> provider;

    public static final int MAX_INPUT = 192 * 1024;
    public static final int MAX_OUTPUT = MAX_INPUT + 5 * ((MAX_INPUT + 4999) / 5000) + 6;
    public final byte[] buffer = new byte[MAX_OUTPUT];

    /** On success replace the prefix with the zlib payload. Zero leaves all input intact. */
    public abstract int compress(int length);
    @Override public abstract void close();
}
