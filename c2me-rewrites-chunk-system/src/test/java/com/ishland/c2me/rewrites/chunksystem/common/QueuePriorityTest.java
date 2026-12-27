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

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.server.world.ChunkTaskScheduler;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.thread.SimpleConsecutiveExecutor;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class QueuePriorityTest {
    @Test
    void firstTaskCanBeReprioritizedEvenWhileItsLevelIsBeingRead() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        var dispatch = new ArrayDeque<Runnable>();
        var order = new ArrayList<ChunkPos>();
        var first = new ChunkPos(1, 0);
        var second = new ChunkPos(2, 0);
        try (var scheduler = new ChunkTaskScheduler(new SimpleConsecutiveExecutor(Runnable::run, "test"), dispatch::add)) {
            scheduler.add(() -> order.add(first), first.toLong(), () -> {
                // The dispatcher took the add but the priority queue is still empty.
                // Dropping this update would let the second chunk run first.
                TheChunkSystem.updatePriority(scheduler, first, 8, 4);
                scheduler.add(() -> order.add(second), second.toLong(), () -> 6);
                return 8;
            });
            while (!dispatch.isEmpty()) dispatch.removeFirst().run();
            assertEquals(List.of(first, second), order);
        }
    }
}
