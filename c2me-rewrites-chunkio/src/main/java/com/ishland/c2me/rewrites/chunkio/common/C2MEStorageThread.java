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

import com.ibm.asyncutil.util.Either;
import com.ishland.c2me.base.common.GlobalExecutors;
import com.ishland.c2me.base.common.structs.RawByteArrayOutputStream;
import com.ishland.c2me.base.common.util.SneakyThrow;
import com.ishland.c2me.base.mixin.access.IRegionBasedStorage;
import com.ishland.c2me.base.mixin.access.IRegionFile;
import io.netty.util.internal.PlatformDependent;
import it.unimi.dsi.fastutil.longs.Long2ReferenceLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArraySet;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.nbt.scanner.NbtScanner;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.ChunkCompressionFormat;
import net.minecraft.world.storage.RegionBasedStorage;
import net.minecraft.world.storage.RegionFile;
import net.minecraft.world.storage.StorageKey;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.function.Function;
import java.util.function.LongFunction;

public class C2MEStorageThread extends Thread {

    private static final Logger LOGGER = LoggerFactory.getLogger("C2ME Storage");

    private static final AtomicLong SERIAL = new AtomicLong(0);

    private final AtomicBoolean closing = new AtomicBoolean(false);
    private final CompletableFuture<Void> closeFuture = new CompletableFuture<>();

    private final RegionBasedStorage storage;
    private final AtomicInteger taskSize = new AtomicInteger();
    private final Long2ReferenceLinkedOpenHashMap<CompletionStage<Either<NbtCompound, byte[]>>> writeBacklog = new Long2ReferenceLinkedOpenHashMap<>();
    private final Long2ReferenceLinkedOpenHashMap<CompletionStage<Either<NbtCompound, byte[]>>> cache = new Long2ReferenceLinkedOpenHashMap<>();
    private final Queue<Runnable> pendingTasks = PlatformDependent.newMpscQueue();
    private final LongFunction<Executor> backgroundExecutorSupplier;
    private final Executor executor = command -> {
        if (Thread.currentThread() == this) {
            command.run();
        } else {
            final boolean empty = this.taskSize.getAndIncrement() == 0;
            pendingTasks.add(command);
            if (empty) this.wakeUp();
        }
    };
    private final ObjectArraySet<CompletableFuture<Void>> writeFutures = new ObjectArraySet<>();
    private final Object sync = new Object();
    private Throwable pendingWriteError;

    public C2MEStorageThread(StorageKey arg, Path path, boolean dsync, LongFunction<Executor> backgroundExecutorSupplier) {
        this.storage = new RegionBasedStorage(arg, path, dsync);
        if (backgroundExecutorSupplier != null) {
            this.backgroundExecutorSupplier = backgroundExecutorSupplier;
        } else {
            Executor executor1 = GlobalExecutors.prioritizedScheduler.executor(16);
            this.backgroundExecutorSupplier = unused -> executor1;
        }
        this.setName("C2ME Storage #%d".formatted(SERIAL.incrementAndGet()));
        this.setDaemon(true);
        this.setUncaughtExceptionHandler((t, e) -> LOGGER.error("Thread %s died".formatted(t), e));
        this.start();
    }

    @Override
    public void run() {
        main_loop:
        while (true) {
            boolean hasWork = false;
            hasWork |= pollTasks();

            runWriteFutureGC();

            if (!hasWork) {
                if (this.closing.get()) {
                    Throwable error = flush0(true);
                    try {
                        this.storage.close();
                    } catch (Throwable t) {
                        if (error == null) error = t;
                        else if (error != t) error.addSuppressed(t);
                    }
                    if (error == null) this.closeFuture.complete(null);
                    else this.closeFuture.completeExceptionally(error);
                    break;
                } else {
                    synchronized (sync) {
                        if (this.taskSize.get() != 0 || this.closing.get()) continue main_loop;
                        try {
                            sync.wait();
                        } catch (InterruptedException ignored) {
                        }
                    }
                }
            }
        }
        LOGGER.info("Storage thread {} stopped", this);
    }

    private boolean pollTasks() {
        boolean hasWork = false;
        hasWork = handleTasks() || hasWork;
        hasWork = writeBacklog() || hasWork;
        return hasWork;
    }

    private void wakeUp() {
        synchronized (sync) {
            sync.notifyAll();
        }
    }

    // Only gate external requests. Compression and other already accepted work
    // must still be able to dispatch its continuations while close drains the queue.
    private <T> CompletableFuture<T> submit(Runnable task, CompletableFuture<T> result) {
        synchronized (sync) {
            if (closing.get()) return CompletableFuture.failedFuture(new CancellationException("Storage closed"));
            if (Thread.currentThread() != this) {
                executor.execute(task);
                return result;
            }
        }
        task.run();
        return result;
    }

    /**
     * Read chunk data from storage
     * @param pos target pos
     * @param scanner if null then ignored, if non-null then used and produce null future
     * @return future
     */
    public CompletableFuture<NbtCompound> getChunkData(long pos, NbtScanner scanner) {
        final CompletableFuture<NbtCompound> future = new CompletableFuture<>();
        return submit(() -> read0(pos, future, scanner), future);
    }

    public CompletableFuture<Void> setChunkData(long pos, @Nullable NbtCompound nbt) {
        return enqueueWrite(pos, CompletableFuture.completedFuture(nbt != null ? Either.left(nbt) : null));
    }

    public CompletableFuture<Void> setChunkData(long pos, @Nullable byte[] data) {
        return enqueueWrite(pos, CompletableFuture.completedFuture(data != null ? Either.right(data) : null));
    }

    public CompletableFuture<Void> setChunkData(long pos, CompletionStage<NbtCompound> nbtFuture) {
        return enqueueWrite(pos, nbtFuture.thenApply(nbt -> nbt != null ? Either.left(nbt) : null));
    }

    public CompletableFuture<Void> setChunkDataRaw(long pos, CompletionStage<byte[]> dataFuture) {
        return enqueueWrite(pos, dataFuture.thenApply(data -> data != null ? Either.right(data) : null));
    }

    CompletableFuture<Void> submitSupplier(long pos, Supplier<NbtCompound> supplier) {
        var result = new CompletableFuture<Void>();
        return submit(() -> {
            var data = CompletableFuture.supplyAsync(supplier, Thread::startVirtualThread)
                    .thenApply(nbt -> nbt != null ? Either.<NbtCompound, byte[]>left(nbt) : null);
            write0(pos, data, result);
        }, result);
    }

    private CompletableFuture<Void> enqueueWrite(long pos, CompletionStage<Either<NbtCompound, byte[]>> data) {
        var result = new CompletableFuture<Void>();
        return submit(() -> write0(pos, data, result), result);
    }

    public CompletableFuture<Void> flush(boolean sync) {
        var result = new CompletableFuture<Void>();
        return submit(() -> {
            var failure = flush0(sync);
            if (failure == null) result.complete(null);
            else result.completeExceptionally(failure);
        }, result);
    }

    private Throwable flush0(boolean sync) {
        try {
            while (true) {
                runWriteFutureGC();
                if (handleTasks()) continue;
                if (writeBacklog()) continue;

                break;
            }
            flushBacklog();
            if (sync) this.storage.sync();
        } catch (Throwable t) {
            if (pendingWriteError == null) pendingWriteError = t;
            else if (pendingWriteError != t) pendingWriteError.addSuppressed(t);
        }
        var error = pendingWriteError;
        pendingWriteError = null;
        return error;
    }

    public StorageKey getStorageKey() {
        return this.storage.getStorageKey();
    }

    public CompletableFuture<Void> close() {
        synchronized (sync) {
            this.closing.set(true);
            this.wakeUp();
        }
        return this.closeFuture.thenApply(Function.identity());
    }

    private boolean handleTasks() {
        boolean hasWork = false;
        Runnable runnable;
        while ((runnable = this.pendingTasks.poll()) != null) {
            hasWork = true;
            this.taskSize.decrementAndGet();
            try {
                runnable.run();
            } catch (Throwable t) {
                LOGGER.error("Error while executing task", t);
            }
        }
        return hasWork;
    }

    CompletableFuture<BitSet> regionCandidates(ChunkPos start) {
        var result = new CompletableFuture<BitSet>();
        return submit(() -> {
            BitSet positions = new BitSet(1024);
            try {
                RegionFile file = ((IRegionBasedStorage) storage).invokeGetRegionFile(start, false);
                if (file != null || !cache.isEmpty()) {
                    for (int i = 0; i < 1024; i++) {
                        int x = start.x() + (i & 31), z = start.z() + (i >> 5);
                        if (cache.containsKey(ChunkPos.toLong(x, z)) || (file != null && file.hasChunk(new ChunkPos(x, z)))) {
                            positions.set(i);
                        }
                    }
                }
            } catch (IOException e) {
                // Preserve the normal per-chunk reads and error reporting on metadata failure.
                positions.set(0, 1024);
            } catch (RuntimeException e) {
                result.completeExceptionally(e);
                return;
            }
            result.complete(positions);
        }, result);
    }

    private void write0(long pos, CompletionStage<Either<NbtCompound, byte[]>> nbt, CompletableFuture<Void> receipt) {
        this.cache.put(pos, nbt);
        this.writeBacklog.put(pos, nbt);
        // A receipt acknowledges prepared data, not durability. Cancelling one
        // must never cancel serialization or the write that owns the data.
        if (nbt instanceof CompletableFuture<?> ready && ready.state() == java.util.concurrent.Future.State.SUCCESS) {
            receipt.complete(null);
        } else {
            nbt.whenComplete((data, failure) -> {
                if (failure == null) receipt.complete(null);
                else receipt.completeExceptionally(failure);
            });
        }
    }

    private void failedWrite(long pos, CompletionStage<Either<NbtCompound, byte[]>> expected, Throwable failure) {
        // Storage thread only. A failed replacement cannot expose the old disk image.
        if (cache.get(pos) != expected) return;
        cache.put(pos, CompletableFuture.failedFuture(failure));
        if (pendingWriteError == null) pendingWriteError = failure;
        LOGGER.error("Failed to write chunk {}", ChunkPos.fromLong(pos), failure);
    }

    private void read0(long pos, CompletableFuture<NbtCompound> future, NbtScanner scanner) {
        if (this.cache.containsKey(pos)) {
            final CompletionStage<Either<NbtCompound, byte[]>> cachedFuture = this.cache.get(pos);
            if (cachedFuture == null) {
                future.complete(null);
            } else {
                cachedFuture.whenComplete((cached, throwable) -> { // mirror vanilla behavior: get the immediate result rather than latest
                    if (throwable != null) {
                        // Retrying a completed failed supplier can recurse indefinitely
                        // on the storage thread. Never substitute older disk data.
                        future.completeExceptionally(throwable);
                        return;
                    }
                    if (cached == null) {
                        future.complete(null);
                    } else if (cached.left().isPresent()) {
                        if (scanner != null) {
                            backgroundExecutorSupplier.apply(pos).execute(() -> {
                                try {
                                    cached.left().get().accept(scanner);
                                    future.complete(null);
                                } catch (Throwable t) {
                                    future.completeExceptionally(t);
                                }
                            });
                        } else {
                            future.complete(cached.left().get());
                        }
                    } else {
                        CompletableFuture.supplyAsync(() -> {
                                    try {
                                        final DataInputStream input = new DataInputStream(new ByteArrayInputStream(cached.right().get()));
                                        if (scanner != null) {
                                            NbtIo.scan(input, scanner, NbtSizeTracker.ofUnlimitedBytes());
                                            return null;
                                        } else {
                                            final NbtCompound compound = NbtIo.readCompound(input);
                                            return compound;
                                        }
                                    } catch (IOException e) {
                                        SneakyThrow.sneaky(e);
                                        return null; // unreachable
                                    }
                                }, backgroundExecutorSupplier.apply(pos))
                                .thenAccept(future::complete)
                                .exceptionally(throwable1 -> {
                                    future.completeExceptionally(throwable1);
                                    return null;
                                });
                    }
                });
            }
        } else {
            scheduleChunkRead(pos, future, scanner);
        }
    }

    private boolean writeBacklog() {
        if (!this.writeBacklog.isEmpty()) {
            final long pos = this.writeBacklog.firstLongKey();
            final CompletionStage<Either<NbtCompound, byte[]>> nbtFuture = this.writeBacklog.removeFirst();
            writeChunk(pos, nbtFuture);
            return true;
        }
        return false;
    }

    private void runWriteFutureGC() {
        this.writeFutures.removeIf(CompletableFuture::isDone);
    }

    private void flushBacklog() {
        // Each tracked stage ends with a continuation on this executor. Wait
        // for the next dispatch instead of allocating allOf wrappers and spinning.
        while (true) {
            while (writeBacklog()) {}
            runWriteFutureGC();
            if (writeFutures.isEmpty()) return;
            if (handleTasks()) continue;
            synchronized (sync) {
                if (taskSize.get() == 0) {
                    try {
                        sync.wait();
                    } catch (InterruptedException ignored) {
                        // An accepted flush still owns its pending writes.
                    }
                }
            }
        }
    }

    private void scheduleChunkRead(long pos, CompletableFuture<NbtCompound> future, NbtScanner scanner) {
        try {
            final ChunkPos pos1 = ChunkPos.fromLong(pos);
            final RegionFile regionFile = ((IRegionBasedStorage) this.storage).invokeGetRegionFile(pos1, false);
            if (regionFile == null) {
                future.complete(null);
                return;
            }
            final DataInputStream chunkInputStream = regionFile.getChunkInputStream(pos1);
            if (chunkInputStream == null) {
                future.complete(null);
                return;
            }
            CompletableFuture.supplyAsync(() -> {
                try {
                    try (DataInputStream inputStream = chunkInputStream) {
                        if (scanner != null) {
                            NbtIo.scan(inputStream, scanner, NbtSizeTracker.ofUnlimitedBytes());
                            return null;
                        } else {
                            return NbtIo.readCompound(inputStream);
                        }
                    }
                } catch (Throwable t) {
                    SneakyThrow.sneaky(t);
                    return null; // Unreachable anyway
                }
            }, backgroundExecutorSupplier.apply(pos)).handle((compound, throwable) -> {
                if (throwable != null) future.completeExceptionally(throwable);
                else future.complete(compound);
                return null;
            });
        } catch (Throwable t) {
            future.completeExceptionally(t);
        }
    }

    private void writeChunk(long pos, CompletionStage<Either<NbtCompound, byte[]>> nbtFuture) {
        CompletionStage<Void> writeFuture1 = nbtFuture.thenAcceptAsync(nbt -> {
            if (nbt == null) {
                if (this.cache.get(pos) == nbtFuture) {
                    try {
                        final ChunkPos pos1 = ChunkPos.fromLong(pos);
                        final RegionFile regionFile = Objects.requireNonNull(((IRegionBasedStorage) this.storage).invokeGetRegionFile(pos1, true));
                        regionFile.delete(pos1);
                        this.cache.remove(pos);
                    } catch (Throwable t) {
                        failedWrite(pos, nbtFuture, t);
                    }
                } // discard old data
            } else {
                ChunkCompressionFormat compressionFormat;
                {
                    final ChunkPos pos1 = ChunkPos.fromLong(pos);
                    try {
                        final RegionFile regionFile = Objects.requireNonNull(((IRegionBasedStorage) this.storage).invokeGetRegionFile(pos1, true));
                        compressionFormat = ((IRegionFile) regionFile).getCompressionFormat();
                    } catch (Throwable t) {
                        LOGGER.warn("Failed to get compression format for chunk %s".formatted(pos1), t);
                        compressionFormat = ChunkCompressionFormat.getCurrentFormat();
                    }
                }
                ChunkCompressionFormat finalCompressionFormat = compressionFormat;
                final CompletableFuture<Void> future = CompletableFuture.supplyAsync(() -> {
                    try {
                        final RawByteArrayOutputStream out = new RawByteArrayOutputStream(8096);
                        // TODO [VanillaCopy] RegionFile.ChunkBuffer
                        out.write(0);
                        out.write(0);
                        out.write(0);
                        out.write(0);
                        out.write(finalCompressionFormat.getId());
                        try (DataOutputStream dataOutputStream = new DataOutputStream(finalCompressionFormat.wrap(out))) {
                            if (nbt.left().isPresent()) {
                                NbtIo.writeCompound(nbt.left().get(), dataOutputStream);
                            } else {
                                dataOutputStream.write(nbt.right().get());
                            }
                        }
                        return out;
                    } catch (Throwable t) {
                        SneakyThrow.sneaky(t);
                        return null; // Unreachable anyway
                    }
                }, GlobalExecutors.prioritizedScheduler.executor(16)).thenAcceptAsync(bytes -> { // still use priority 16 for writes
                    if (this.cache.get(pos) == nbtFuture) {
                        try {
                            final ChunkPos pos1 = ChunkPos.fromLong(pos);
                            final RegionFile regionFile = Objects.requireNonNull(((IRegionBasedStorage) this.storage).invokeGetRegionFile(pos1, true));
                            ByteBuffer byteBuffer = bytes.asByteBuffer();
                            // TODO [VanillaCopy] RegionFile.ChunkBuffer
                            byteBuffer.putInt(0, bytes.size() - 5 + 1);
                            ((IRegionFile) regionFile).invokeWriteChunk(pos1, byteBuffer);
                            this.cache.remove(pos);
                        } catch (Throwable t) {
                            SneakyThrow.sneaky(t);
                        }
                    }
                }, this.executor).handleAsync((unused, throwable) -> {
                    if (throwable != null) failedWrite(pos, nbtFuture, throwable);
                    return null;
                }, this.executor);
                this.writeFutures.add(future);
            }
        }, this.executor).whenCompleteAsync((unused, failure) -> {
            if (failure != null) failedWrite(pos, nbtFuture, failure);
        }, this.executor);
        this.writeFutures.add(writeFuture1.toCompletableFuture());
    }
}
