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

package com.ishland.c2me.rewrites.chunksystem.common;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.rewrites.chunksystem.common.ducks.ILightWorkProvider;
import net.minecraft.server.world.ChunkLevelType;
import net.minecraft.server.world.ChunkLevels;
import net.minecraft.server.world.ChunkTaskScheduler;
import net.minecraft.server.world.LevelPrioritizedQueue;
import net.minecraft.server.world.ServerLightingProvider;

import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Counts the unfinished tasks of one light engine, so that unloading a chunk can wait for the tasks submitted
 * before it without queueing anything. The vanilla queue runs the lowest level first and an unloading chunk has the
 * highest one, so a barrier in the queue was starved by steady generation, as was the light cleanup of unloaded
 * chunks. For the same reason no light task is queued above the level of a full chunk.
 */
public final class LightWork {

    /** False if the light engine or its queue is changed, by ScalableLux for example. Then both are left alone. */
    public static final boolean VANILLA = WorldgenMixins.unmodified(
            ServerLightingProvider.class, ChunkTaskScheduler.class, LevelPrioritizedQueue.class);
    private static final int MAX_LEVEL = ChunkLevels.getLevelFromType(ChunkLevelType.FULL);
    private static final CompletableFuture<Void> IDLE = CompletableFuture.completedFuture(null);

    /** The tasks submitted between two barriers. */
    public static final class Epoch {
        private final CompletableFuture<Void> done = new CompletableFuture<>();
        private int pending;
    }

    /** Runs on the light thread, once more for each time an exception interrupts its batch. */
    public static final class Task implements Runnable {
        private final Runnable task;
        private final Epoch epoch;
        private final List<Epoch> ran;
        private boolean counted;

        public Task(Runnable task, Epoch epoch, List<Epoch> ran) {
            this.task = task;
            this.epoch = epoch;
            this.ran = ran;
        }

        @Override
        public void run() {
            this.task.run();
            if (!this.counted) {
                this.counted = true;
                this.ran.add(this.epoch);
            }
        }
    }

    private final ArrayDeque<Epoch> closed = new ArrayDeque<>();
    private Epoch current = new Epoch();

    public static int queueLevel(int level) {
        return Math.min(level, MAX_LEVEL);
    }

    /**
     * What a chunk waits for before it is saved and unloaded: every light task submitted so far, and with a changed
     * light engine whatever that engine does for the chunk.
     */
    public static CompletableFuture<?> barrier(ServerLightingProvider lighting, int chunkX, int chunkZ) {
        return VANILLA ? ((ILightWorkProvider) lighting).c2me$lightWork().finished() : lighting.enqueue(chunkX, chunkZ);
    }

    public synchronized Epoch submitted() {
        this.current.pending++;
        return this.current;
    }

    /**
     * Completes once every task submitted before this call has run.
     */
    synchronized CompletableFuture<Void> finished() {
        if (this.current.pending != 0) {
            this.closed.add(this.current);
            this.current = new Epoch();
        }
        return this.closed.isEmpty() ? IDLE : this.closed.getLast().done;
    }

    /**
     * Call once the work of the tasks is complete, with the epoch {@link #submitted} returned for each.
     */
    public void ran(List<Epoch> tasks) {
        ArrayDeque<Epoch> done = null;
        synchronized (this) {
            for (Epoch epoch : tasks) {
                epoch.pending--;
            }
            while (!this.closed.isEmpty() && this.closed.getFirst().pending == 0) {
                if (done == null) done = new ArrayDeque<>();
                done.add(this.closed.removeFirst());
            }
        }
        if (done != null) {
            for (Epoch epoch : done) {
                epoch.done.complete(null);
            }
        }
    }
}
