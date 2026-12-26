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

import com.google.common.util.concurrent.ThreadFactoryBuilder;
import com.ishland.c2me.threading.lighting.own.OwnLight;
import net.minecraft.world.chunk.ChunkProvider;
import net.minecraft.world.chunk.light.ChunkLightProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Runs one batch's block engine work beside its sky engine work. The engines write no common state: each sees its
 * own calls in vanilla's order, and nothing another thread can see changes until both are done. Then the
 * light thread installs queued sections and publishes, block engine first and then sky, exactly as
 * LightingProvider.doLightUpdates orders them.
 * <p>
 * The block engine's share of the PRE_UPDATE tasks is handed over while the light thread runs them
 * ({@link #begin}), the sky engine's share stays there. POST_UPDATE tasks are untouched.
 */
public final class EngineSplit {
    // Waking the second thread costs more than a few hundred queue entries.
    private static final int WORTH_SPLITTING = 256;
    // Handing calls over one by one would wake the thread for each.
    private static final int HANDOVER = 64;

    public interface Engine {
        /** Queued checks, decreases and increases. */
        int c2me$pendingEntries();

        /** doLightUpdates up to, not including, the installation of queued sections and publication. */
        int c2me$compute();

        /** The rest of doLightUpdates. */
        void c2me$publish();

        /** The chunks the engine reads. */
        ChunkProvider c2me$chunks();

        /** Merges a chunk's own light with this batch and leaves out the seeds queued until the release. */
        void c2me$adopt(OwnLight own);

        void c2me$release();

        /** Whether a neighbor of a lit block can wrap around the 12 bits of height in a packed position. */
        boolean c2me$wrapsVertically();
    }

    private final ExecutorService thread;
    // After closing, what is left runs on the thread that hands it over, once its predecessor is done.
    private final Executor executor;
    // The rest is used by the light thread only.
    private List<Runnable> handover; // null unless this batch hands the block calls over
    private CompletableFuture<Void> handedOver;

    public EngineSplit(String threadName) {
        // Starts its thread on first use, and refuses work once closed.
        this.thread = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
                new ThreadFactoryBuilder().setPriority(Thread.NORM_PRIORITY - 1).setDaemon(true)
                        .setNameFormat(threadName).build());
        this.executor = task -> {
            try {
                this.thread.execute(task);
            } catch (RejectedExecutionException closed) {
                task.run();
            }
        };
    }

    /** Starts handing over the block engine calls of a batch. Ends with {@link #end}. */
    public void begin() {
        this.handover = new ArrayList<>(HANDOVER);
        this.handedOver = CompletableFuture.completedFuture(null);
    }

    public void handOver(Runnable blockCall) {
        this.handover.add(blockCall);
        if (this.handover.size() == HANDOVER) this.flush();
    }

    private void flush() {
        if (this.handover.isEmpty()) return;
        final List<Runnable> calls = this.handover;
        this.handover = new ArrayList<>(HANDOVER);
        this.handedOver = this.handedOver.thenRunAsync(() -> calls.forEach(Runnable::run), this.executor);
    }

    /** Waits for every handed over call. Safe to call if the batch failed or never reached its light updates. */
    public void end() {
        if (this.handover == null) return;
        try {
            this.flush();
            await(this.handedOver);
        } finally {
            this.handover = null;
            this.handedOver = null;
        }
    }

    private static <T> T await(CompletableFuture<T> result) {
        try {
            return result.join();
        } catch (CompletionException failure) {
            throw sneaky(failure.getCause() != null ? failure.getCause() : failure);
        }
    }

    /** LightingProvider.doLightUpdates for both engines, or -1 if this batch should run it itself. */
    public int run(ChunkLightProvider<?, ?> blockProvider, ChunkLightProvider<?, ?> skyProvider) {
        final Engine block = (Engine) blockProvider;
        final Engine sky = (Engine) skyProvider;
        final CompletableFuture<Integer> blockResult;
        if (this.handover != null) {
            this.flush();
            blockResult = this.handedOver.thenApplyAsync(_ -> block.c2me$compute(), this.executor);
        } else {
            if (!LightPaths.SPLIT || block.c2me$pendingEntries() < WORTH_SPLITTING
                    || sky.c2me$pendingEntries() < WORTH_SPLITTING) {
                return -1;
            }
            blockResult = CompletableFuture.supplyAsync(block::c2me$compute, this.executor);
        }

        int count;
        try {
            count = sky.c2me$compute();
        } catch (Throwable failure) {
            try {
                blockResult.join();
            } catch (Throwable alsoFailed) {
                if (failure != alsoFailed) failure.addSuppressed(alsoFailed);
            }
            throw failure;
        }
        count += await(blockResult);
        block.c2me$publish();
        sky.c2me$publish();
        return count;
    }

    public void close() {
        this.thread.shutdown();
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> RuntimeException sneaky(Throwable failure) throws T {
        throw (T) failure;
    }
}
