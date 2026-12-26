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

package com.ishland.c2me.base.common.util;

/**
 * Data that counts its writes, so that whoever read it on another thread can tell later whether what it read
 * still holds. The version moves with the writes that can change light and is odd while one is under way; the
 * count of all writes moves before each. Writers of one object exclude each other.
 */
public interface ContentVersion {
    /** A write that cannot have changed light. */
    int NOTHING = -2;
    /** A write that may have changed light at any position. */
    int EVERYWHERE = -1;

    /** Before a write. */
    void c2me$beginWrite();

    /**
     * After a write, with where it can have changed light: {@link #NOTHING}, {@link #EVERYWHERE} or the one
     * position written, as {@code y << 8 | z << 4 | x} within a section.
     */
    void c2me$endWrite(int changed);

    /** To be taken before reading what it counts. */
    int c2me$version();

    /** Whether light cannot have changed since the version was taken and what was read after it is complete. */
    boolean c2me$isUnchanged(int version);

    /** Tells the next fill of a container that it cannot change light: its writer knows what it fills over. */
    default void c2me$expectHarmlessFill() {
    }

    /** All writes so far: a read that threw while this moved read something half written. */
    int c2me$writes();
}
