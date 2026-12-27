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

package com.ishland.c2me.rewrites.chunkio.common;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.scanner.NbtCollector;
import net.minecraft.world.World;
import net.minecraft.world.storage.StorageKey;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FailedWriteTest {
    private static final long POS = 2L;
    private C2MEStorageThread storage;
    private final NbtCompound saved = new NbtCompound();

    @BeforeAll
    static void bootstrap() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
    }

    private static <T> T await(CompletableFuture<T> future) throws Exception {
        return future.get(5, TimeUnit.SECONDS);
    }

    @BeforeEach
    void open(@TempDir Path directory) throws Exception {
        storage = new C2MEStorageThread(new StorageKey("test", World.OVERWORLD, "chunk"), directory, false, null);
        saved.putInt("id", 42);
        await(storage.setChunkData(POS, saved));
        await(storage.flush(true));
    }

    @AfterEach
    void close() throws Exception {
        await(storage.close());
    }

    @Test
    void readAfterSerializationFailureReturnsTheLastSavedChunk() throws Exception {
        await(storage.setChunkData(POS, CompletableFuture.failedFuture(new IllegalStateException("serialization failed"))));
        assertEquals(saved, await(storage.getChunkData(POS, null)));
        await(storage.setChunkDataRaw(POS + 1, CompletableFuture.failedFuture(new IllegalStateException("no data"))));
        await(storage.flush(true));
        assertNull(await(storage.getChunkData(POS + 1, null)));
    }

    @Test
    void allWaitingReadersAndScannersRetryOnFailure() throws Exception {
        var pending = new CompletableFuture<NbtCompound>();
        await(storage.setChunkData(POS, pending));
        var scanner = new NbtCollector();
        var first = storage.getChunkData(POS, null);
        var second = storage.getChunkData(POS, null);
        var scan = storage.getChunkData(POS, scanner);
        try {
            // A later read of an unrelated position is a barrier for the storage queue.
            assertNull(await(storage.getChunkData(POS + 1, null)));
            assertFalse(first.isDone());
            assertFalse(second.isDone());
            assertFalse(scan.isDone());
        } finally {
            pending.completeExceptionally(new IllegalStateException("serialization failed"));
        }
        assertEquals(saved, await(first));
        assertEquals(saved, await(second));
        assertNull(await(scan));
        assertEquals(saved, scanner.getRoot());
    }

    @Test
    void failureDoesNotEvictANewerWrite() throws Exception {
        var older = new CompletableFuture<byte[]>();
        var newer = new CompletableFuture<NbtCompound>();
        var replacement = new NbtCompound();
        replacement.putInt("id", 99);
        await(storage.setChunkDataRaw(POS, older));
        var read = storage.getChunkData(POS, null);
        try {
            await(storage.setChunkData(POS, newer));
            older.cancel(false);
            assertNull(await(storage.getChunkData(POS + 1, null)));
            assertFalse(read.isDone());
        } finally {
            older.cancel(false);
            newer.complete(replacement);
        }
        assertEquals(replacement, await(read));
        await(storage.flush(true));
        assertEquals(replacement, await(storage.getChunkData(POS, null)));
    }

    @Test
    void nullResultDeletesButNullStageIsNotADelete() throws Exception {
        assertThrows(NullPointerException.class, () -> storage.setChunkData(POS, (CompletionStage<NbtCompound>) null));
        assertThrows(NullPointerException.class, () -> storage.setChunkDataRaw(POS, null));
        assertEquals(saved, await(storage.getChunkData(POS, null)));
        var pending = new CompletableFuture<NbtCompound>();
        await(storage.setChunkData(POS, pending));
        var read = storage.getChunkData(POS, null);
        pending.complete(null);
        assertNull(await(read));
        await(storage.flush(true));
        assertNull(await(storage.getChunkData(POS, null)));
    }
}
