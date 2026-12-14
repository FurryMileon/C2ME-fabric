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

import com.google.common.base.Preconditions;
import com.ishland.c2me.base.common.theinterface.IDirectStorage;
import com.ishland.c2me.base.common.theinterface.IRegionPresence;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.scanner.NbtScanner;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.StorageIoWorker;
import net.minecraft.world.storage.StorageKey;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.LongFunction;
import java.util.function.Supplier;

public class C2MEStorageVanillaInterface extends StorageIoWorker implements IDirectStorage, IRegionPresence {

    private static final ScopedValue<Boolean> STOPPING = ScopedValue.newInstance();

    public static void duringShutdown(Runnable shutdown) {
        ScopedValue.where(STOPPING, true).run(shutdown);
    }

    private final C2MEStorageThread backend;

    @Override
    public CompletableFuture<BitSet> c2me$regionCandidates(ChunkPos regionStart) {
        return backend.regionCandidates(regionStart);
    }

    public C2MEStorageVanillaInterface(StorageKey arg, Path path, boolean dsync, LongFunction<Executor> backgroundExecutorSupplier) {
        super(arg, path, dsync);
        this.backend = new C2MEStorageThread(arg, path, dsync, backgroundExecutorSupplier);
    }

    @Override
    public CompletableFuture<Void> setResult(ChunkPos pos, @Nullable NbtCompound nbt) {
        return this.backend.setChunkData(pos.toLong(), nbt);
    }

    @Override
    public CompletableFuture<Void> setResult(ChunkPos pos, Supplier<NbtCompound> nbtSupplier) {
        return this.backend.submitSupplier(pos.toLong(), nbtSupplier);
    }

    @Override
    public CompletableFuture<Optional<NbtCompound>> readChunkData(ChunkPos pos) {
        return this.backend.getChunkData(pos.toLong(), null).thenApply(Optional::ofNullable);
    }

    @Override
    public CompletableFuture<Void> setRawChunkData(ChunkPos pos, CompletableFuture<byte[]> data) {
        return this.backend.setChunkDataRaw(pos.toLong(), data);
    }

    @Override
    public CompletableFuture<Void> completeAll(boolean sync) {
        var flush = this.backend.flush(true);
        if (!STOPPING.isBound()) return flush;
        // Shutdown joins each flush before moving to the next world. Report the
        // failure here rather than abandoning entity saves and all remaining worlds.
        return flush.exceptionally(error -> {
            org.slf4j.LoggerFactory.getLogger(C2MEStorageVanillaInterface.class)
                    .error("Failed to flush {} during shutdown; continuing remaining saves", getStorageKey(), error);
            return null;
        });
    }

    @Override
    public CompletableFuture<Void> scanChunk(ChunkPos pos, NbtScanner scanner) {
        Preconditions.checkNotNull(scanner, "scanner");
        return this.backend.getChunkData(pos.toLong(), scanner).thenApply(unused -> null);
    }

    @Override
    public void close() throws IOException {
        try {
            this.backend.close().join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof IOException io) throw io;
            throw new IOException("Failed to close " + getStorageKey(), e.getCause());
        }
    }

    @Override
    public boolean needsBlending(ChunkPos chunkPos, int i) {
        return super.needsBlending(chunkPos, i);
    }


    @Override
    public CompletableFuture<Void> setRawChunkData(ChunkPos pos, byte[] data) {
        return this.backend.setChunkData(pos.toLong(), data);
    }

    @Override
    public StorageKey getStorageKey() {
        return this.backend.getStorageKey();
    }
}
