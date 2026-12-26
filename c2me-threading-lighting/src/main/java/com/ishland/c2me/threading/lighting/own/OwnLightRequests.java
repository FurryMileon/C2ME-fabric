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

import net.minecraft.util.math.ChunkPos;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * The light worked out for chunks that are queued to be lit. Each travels with the light task of its own
 * request, so it lives and dies with that task.
 */
public final class OwnLightRequests {
    // Each holds a few hundred kilobytes: past this many waiting ones, leave the work to the engines.
    private static final int LIMIT = 1024;

    private final AtomicInteger waiting = new AtomicInteger();
    private OwnLight current; // of the task the light thread is running

    /** Takes one of the places for waiting light, to be given back or filled by {@link #carry}. */
    public boolean reserve() {
        if (this.waiting.incrementAndGet() <= LIMIT) return true;
        this.waiting.decrementAndGet();
        return false;
    }

    public void unreserve() {
        this.waiting.decrementAndGet();
    }

    public Runnable carry(OwnLight own, Runnable task) {
        return new Runnable() {
            private OwnLight carried = own;

            @Override
            public void run() {
                OwnLightRequests.this.current = this.carried;
                try {
                    task.run();
                } finally {
                    OwnLightRequests.this.current = null;
                }
                // A batch that threw runs its tasks again, so keep it until one run gets through.
                if (this.carried != null) {
                    this.carried = null;
                    OwnLightRequests.this.waiting.getAndDecrement();
                }
            }
        };
    }

    /** The light carried by the running task, if it is for this chunk. */
    public OwnLight take(ChunkPos pos) {
        final OwnLight own = this.current;
        if (own == null || !own.pos().equals(pos)) return null;
        this.current = null;
        return own;
    }
}
