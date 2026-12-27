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

package com.ishland.c2me.opts.worldgen.general.common.region;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.tick.ChunkTickScheduler;
import net.minecraft.world.tick.OrderedTick;
import net.minecraft.world.tick.Tick;
import net.minecraft.world.tick.TickPriority;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PendingTickIndexTest {
    private final Object type = new Object();
    private final List<Tick<Object>> ticks = List.of(tick(1), tick(2), tick(3));

    private Tick<Object> tick(int i) {
        return new Tick<>(type, new BlockPos(1, i, 2), i, TickPriority.NORMAL);
    }

    @Test
    void pendingDuplicatesAreRejectedBeforeTicksAreUnpacked() {
        var scheduler = new ChunkTickScheduler<>(ticks);
        assertEquals(ticks, scheduler.collectTicks(42));
        scheduler.scheduleTick(OrderedTick.create(type, tick(2).pos()));
        assertEquals(ticks, scheduler.collectTicks(42));
        scheduler.scheduleTick(OrderedTick.create(new Object(), tick(2).pos()));
        assertEquals(4, scheduler.getTickCount());
    }

    @Test
    void firstCallbackSeesTicksStillWaitingToBeUnpacked() {
        var scheduler = new ChunkTickScheduler<>(ticks);
        var visible = new ArrayList<Boolean>();
        scheduler.setTickConsumer((owner, tick) -> visible.add(owner.isQueued(tick(3).pos(), type)));
        scheduler.disable(42L);
        assertEquals(List.of(true, true, true), visible);
        assertEquals(tick(1).pos(), scheduler.pollNextTick().pos());
        assertFalse(scheduler.isQueued(tick(1).pos(), type));
        assertTrue(scheduler.isQueued(tick(2).pos(), type));
    }

    @Test
    void externallyMutableKeysKeepTheOriginalSnapshot() {
        var mutable = new BlockPos.Mutable(1, 2, 3);
        var pending = List.of(tick(1), tick(2), new Tick<>(type, mutable, 1, TickPriority.NORMAL));
        var scheduler = new ChunkTickScheduler<>(pending);
        mutable.set(4, 5, 6);
        assertTrue(scheduler.isQueued(new BlockPos(1, 2, 3), type));
        assertFalse(scheduler.isQueued(mutable, type));
    }
}
