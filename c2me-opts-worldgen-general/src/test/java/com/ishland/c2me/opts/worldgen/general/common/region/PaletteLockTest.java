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

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.util.crash.CrashException;
import net.minecraft.world.chunk.PaletteProvider;
import net.minecraft.world.chunk.PalettedContainer;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaletteLockTest {
    @Test
    void conflictingAccessReportsTheSameCrashToBothCallersOnlyForThatContainer() throws Exception {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        var provider = PaletteProvider.forBlockStates(Block.STATE_IDS);
        var palette = new PalettedContainer<>(Blocks.AIR.getDefaultState(), provider);
        var other = new PalettedContainer<>(Blocks.AIR.getDefaultState(), provider);
        var failure = new CompletableFuture<CrashException>();
        var trying = new CountDownLatch(1);
        palette.lock();
        Thread contender = Thread.ofPlatform().daemon().start(() -> {
            try {
                other.lock();
                other.unlock();
                trying.countDown();
                palette.lock();
                failure.complete(null);
            } catch (CrashException expected) {
                failure.complete(expected);
            } catch (Throwable t) {
                failure.completeExceptionally(t);
            }
        });
        try {
            assertTrue(trying.await(5, TimeUnit.SECONDS));
            // Wait for the detector to record the conflict, not merely for the contender to start.
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (LockSupport.getBlocker(contender) == null && !failure.isDone() && System.nanoTime() < until) {
                Thread.yield();
            }
            assertTrue(LockSupport.getBlocker(contender) != null, "Contender did not wait for the detector");
            var ownerFailure = assertThrows(CrashException.class, palette::unlock);
            assertSame(ownerFailure, failure.get(5, TimeUnit.SECONDS));
        } finally {
            contender.interrupt();
            contender.join(5000);
        }
        other.lock();
        other.unlock();
    }
}
