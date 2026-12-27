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

package com.ishland.c2me.base.common.scheduler;

import com.ishland.flowsched.executor.ExecutorManager;
import com.ishland.flowsched.executor.LockToken;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ScheduledTaskTest {
    @Test
    void throwingBeforeReturningAFutureStillRunsCleanupAndReleasesTheChunk() throws Exception {
        ExecutorManager manager = new ExecutorManager(1);
        try {
            LockToken[] lock = {new LockTokenImpl(1, 42, LockTokenImpl.Usage.WORLDGEN)};
            AtomicInteger cleaned = new AtomicInteger();
            RuntimeException failure = new IllegalStateException("generation failed");
            ScheduledTask<Void> failed = new ScheduledTask<>(42, () -> { throw failure; }, lock);
            failed.addPostExec(cleaned::incrementAndGet);
            manager.schedule(failed, 1);
            ExecutionException error = assertThrows(ExecutionException.class, () -> failed.getFuture().get(5, TimeUnit.SECONDS));
            assertSame(failure, error.getCause());

            // The first future settles before its post-execution callbacks. Observe cleanup from the next task.
            ScheduledTask<Integer> next = new ScheduledTask<>(42, () -> CompletableFuture.completedFuture(cleaned.get()), lock);
            manager.schedule(next, 1);
            assertEquals(1, next.getFuture().get(5, TimeUnit.SECONDS));
        } finally {
            manager.shutdown();
        }
    }
}
