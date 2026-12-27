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

package com.ishland.c2me.rewrites.chunksystem.common.statuses;

import com.ishland.c2me.base.common.scheduler.LockTokenImpl;
import com.ishland.c2me.base.common.scheduler.ScheduledTask;
import com.ishland.c2me.base.common.scheduler.SchedulingManager;
import com.ishland.c2me.base.common.threadstate.ThreadInstrumentation;
import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.base.mixin.access.IThreadedAnvilChunkStorage;
import com.ishland.c2me.rewrites.chunksystem.common.ChunkLoadingContext;
import com.ishland.c2me.rewrites.chunksystem.common.ChunkState;
import com.ishland.c2me.rewrites.chunksystem.common.NewChunkStatus;
import com.ishland.c2me.rewrites.chunksystem.common.threadstate.ChunkTaskWork;
import com.ishland.flowsched.executor.LockToken;
import com.ishland.flowsched.scheduler.Cancellable;
import com.ishland.flowsched.scheduler.ItemHolder;
import com.ishland.flowsched.scheduler.KeyStatusPair;
import com.ishland.flowsched.scheduler.StatusAdvancingScheduler;
import io.reactivex.rxjava3.core.Completable;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import net.minecraft.util.collection.BoundedRegionArray;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.AbstractChunkHolder;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkGenerationContext;
import net.minecraft.world.chunk.ChunkGenerationStep;
import net.minecraft.world.chunk.ChunkGenerationSteps;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.GenerationDependencies;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.chunk.WrapperProtoChunk;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

public class VanillaWorldGenerationDelegate extends NewChunkStatus {

    private static final Logger LOGGER = LoggerFactory.getLogger("VanillaWorldGenerationDelegate");

    private static KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>[] getDependencyFromStep(ChunkGenerationStep step) {
        ArrayList<KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>> deps = new ArrayList<>();
        final GenerationDependencies directDependencies = step.directDependencies();
        for (int x = -directDependencies.getMaxLevel(); x <= directDependencies.getMaxLevel(); x++) {
            for (int z = -directDependencies.getMaxLevel(); z <= directDependencies.getMaxLevel(); z++) {
                if (x == 0 && z == 0) continue;
                final KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext> dep =
                        new KeyStatusPair<>(
                                new ChunkPos(x, z), fromVanillaStatus(directDependencies.get(Math.max(Math.abs(x), Math.abs(z))))
                        );
                deps.add(dep);
            }
        }

        return deps.toArray(KeyStatusPair[]::new);
    }

    public static <T> CompletableFuture<T> runTaskWithLockRadius(ChunkPos target, int radius, SchedulingManager schedulingManager, Supplier<CompletableFuture<T>> action) {
        return runTaskWithLockArea(target.x() - radius, target.z() - radius, radius * 2 + 1, radius * 2 + 1, schedulingManager, action);
    }

    public static <T> CompletableFuture<T> runTaskWithLockArea(int baseChunkX, int baseChunkZ, int sizeX, int sizeZ, SchedulingManager schedulingManager, Supplier<CompletableFuture<T>> action) {
        LockToken[] lockTargets = new LockToken[sizeX * sizeZ];
        int index = 0;
        for (int dx = 0; dx < sizeX; dx++)
            for (int dz = 0; dz < sizeZ; dz++)
                lockTargets[index++] = new LockTokenImpl(schedulingManager.getId(), ChunkPos.toLong(baseChunkX + dx, baseChunkZ + dz), LockTokenImpl.Usage.WORLDGEN);

        final ScheduledTask<T> task = new ScheduledTask<>(
                ChunkPos.toLong(baseChunkX, baseChunkZ),
                action,
                lockTargets);
        schedulingManager.enqueue(task);
        return task.getFuture();
    }

    private final ChunkStatus status;
    private final KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>[] genDeps;
    private final KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>[] loadDeps;
    private final int genDepsRadius;
    private final int loadDepsRadius;
    // A generation step can reuse a square pinned at STRUCTURE_STARTS. Its loading dependencies must be
    // empty: once the step has run it must not depend on a view that can expire on the next flush.
    private final KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>[] aboveStarts;
    private final boolean pinsStarts;
    private record PinnedSquare(ChunkPos center, int radius, BoundedRegionArray<AbstractChunkHolder> holders) {}

    private static final class Reuse {
        static final boolean SUPPORTED = WorldgenMixins.privateStorage(BoundedRegionArray.class, Object[].class)
                && WorldgenMixins.unmodified(ChunkPos.class, KeyStatusPair.class, NewChunkStatus.class, ItemHolder.class,
                        StatusAdvancingScheduler.class, VanillaWorldGenerationDelegate.class, ChunkLoadingContext.class);
    }

    @Nullable
    private final KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>[] toRemove;
    @Nullable
    private final KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>[] toAdd;

    public VanillaWorldGenerationDelegate(int ordinal, ChunkStatus status) {
        super(ordinal, status);
        this.status = status;
        final ChunkGenerationStep genStep = ChunkGenerationSteps.GENERATION.get(status);
        final ChunkGenerationStep loadStep = ChunkGenerationSteps.LOADING.get(status);
        this.genDeps = getDependencyFromStep(genStep);
        this.loadDeps = getDependencyFromStep(loadStep);
        this.genDepsRadius = genStep.directDependencies().getMaxLevel();
        this.loadDepsRadius = loadStep.directDependencies().getMaxLevel();
        // While registering STRUCTURE_STARTS itself its delegate does not yet exist, even if a mod
        // has given that step a non-zero dependency radius.
        if (genDepsRadius > 1 && loadDeps.length == 0 && status.getIndex() > ChunkStatus.STRUCTURE_STARTS.getIndex()
                && getClass() == VanillaWorldGenerationDelegate.class) {
            int starts = fromVanillaStatus(ChunkStatus.STRUCTURE_STARTS).ordinal();
            this.aboveStarts = Arrays.stream(genDeps).filter(pair -> pair.status().ordinal() > starts)
                    .toArray(KeyStatusPair[]::new);
            this.pinsStarts = Arrays.stream(genDeps).allMatch(pair -> pair.status().ordinal() >= starts);
        } else {
            this.aboveStarts = null;
            this.pinsStarts = false;
        }

        if (this.genDeps.length != this.loadDeps.length) {
            ObjectOpenHashSet<KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>> toRemove = new ObjectOpenHashSet<>(genDeps);
            toRemove.removeAll(List.of(loadDeps));
            this.toRemove = toRemove.toArray(KeyStatusPair[]::new);

            ObjectOpenHashSet<KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>> toAdd = new ObjectOpenHashSet<>(loadDeps);
            toAdd.removeAll(List.of(genDeps));
            this.toAdd = toAdd.toArray(KeyStatusPair[]::new);
        } else {
            if (Arrays.equals(this.genDeps, this.loadDeps)) {
                this.toRemove = EMPTY_DEPENDENCIES;
                this.toAdd = EMPTY_DEPENDENCIES;
            } else {
                LOGGER.warn("VanillaWorldGenerationDelegate with status {} has the same dependencies length for generation and loading", status);
                this.toRemove = null;
                this.toAdd = null;
            }
        }
    }

    private PinnedSquare pinnedSquare(ItemHolder<ChunkPos, ChunkState, ChunkLoadingContext, ?> holder, Chunk chunk) {
        if (aboveStarts != null && holder.getPinnedDependencyView() instanceof PinnedSquare square
                && square.radius == genDepsRadius && square.center.equals(chunk.getPos())) {
            return square;
        }
        return null;
    }

    /**
     * The holders around the chunk being upgraded. The pending dependencies, listed in the order of
     * getDependencyFromStep, already pin them, so their positions usually give the holder without a lookup.
     */
    private BoundedRegionArray<AbstractChunkHolder> holdersAround(ChunkLoadingContext context, ChunkPos pos, int radius) {
        final int size = radius * 2 + 1;
        final int center = radius * size + radius;
        final KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>[] dependencies = context.dependencies();
        final var holders = context.holder().getDependencyHolders(this);
        return BoundedRegionArray.create(pos.x(), pos.z(), radius, (x, z) -> {
            if (x == pos.x() && z == pos.z()) return context.holder().getUserData().get();
            int index = (x - pos.x() + radius) * size + (z - pos.z() + radius);
            if (index > center) index--;
            if (holders != null && index < holders.length && holders[index] != null
                    && dependencies[index].key().x() == x && dependencies[index].key().z() == z) {
                return holders[index].getUserData().get();
            }
            return context.theChunkSystem().getHolder(new ChunkPos(x, z)).getUserData().get();
        });
    }

    @Override
    public Completable upgradeToThis(ChunkLoadingContext context, Cancellable cancellable) {
//        if (context.holder().getKey().equals(new ChunkPos(100, 100)) && this.status == ChunkStatus.FEATURES) {
//            throw new RuntimeException("boom");
//        }
        final ChunkState state = context.holder().getItem().get();
        if (state.reachedStatus().isAtLeast(this.status)) {
            return Completable.complete();
        }
        final ChunkGenerationContext chunkGenerationContext = ((IThreadedAnvilChunkStorage) context.tacs()).getGenerationContext();
        Chunk chunk = state.chunk();
        if (chunk.getStatus().isAtLeast(status)) {
            BoundedRegionArray<AbstractChunkHolder> boundedRegionArray = holdersAround(context, chunk.getPos(), this.loadDepsRadius);
            try (var ignored = ThreadInstrumentation.getCurrent().begin(new ChunkTaskWork(context, this, true))) {
                return Completable.defer(() -> Completable.fromCompletionStage(
                        ChunkGenerationSteps.LOADING.get(status)
                                .run(((IThreadedAnvilChunkStorage) context.tacs()).getGenerationContext(), boundedRegionArray, chunk)
                                .whenComplete((chunk1, throwable) -> {
                                    if (chunk1 != null) {
                                        context.holder().getItem().set(new ChunkState(chunk1, (ProtoChunk) chunk1, this.status, chunk1 instanceof WrapperProtoChunk));
                                    }
                                })
                ));
            }
        } else {
            final ChunkGenerationStep step = ChunkGenerationSteps.GENERATION.get(status);

            final PinnedSquare square = pinnedSquare(context.holder(), chunk);
            final BoundedRegionArray<AbstractChunkHolder> boundedRegionArray;
            if (square != null) {
                boundedRegionArray = square.holders;
            } else {
                boundedRegionArray = holdersAround(context, chunk.getPos(), this.genDepsRadius);
                if (pinsStarts && Reuse.SUPPORTED && context.dependencies().length == genDeps.length
                        && chunk.getPos().equals(context.holder().getKey())) {
                    context.holder().setPinnedDependencyView(new PinnedSquare(chunk.getPos(), genDepsRadius, boundedRegionArray));
                }
            }

            int radius = Math.max(0, step.blockStateWriteRadius());
            return Completable.defer(() -> Completable.fromCompletionStage(runTaskWithLockRadius(chunk.getPos(), radius, context.schedulingManager(),
                    () -> {
                        try (var ignored = ThreadInstrumentation.getCurrent().begin(new ChunkTaskWork(context, this, true))) {
                            return step.run(chunkGenerationContext, boundedRegionArray, chunk)
                                    .whenComplete((chunk1, throwable) -> {
                                        if (chunk1 != null) {
                                            context.holder().getItem().set(new ChunkState(chunk1, (ProtoChunk) chunk1, this.status, chunk1 instanceof WrapperProtoChunk));
                                        }
                                    }).thenAccept(__ -> {
                                    });
                        }
                    }
            )));
        }
    }

    @Override
    public Completable postUpgradeToThis(ChunkLoadingContext context) {
        return Completable.complete();
    }

    @Override
    public Completable preDowngradeFromThis(ChunkLoadingContext context, Cancellable cancellable) {
        return Completable.complete();
    }

    @Override
    public Completable downgradeFromThis(ChunkLoadingContext context, Cancellable cancellable) {
        return Completable.complete();
    }

    @Override
    public boolean hasUniqueDependencyKeys() {
        // A square (or a filtered subset) visits each position once. Batch only large, temporary requests.
        return aboveStarts != null && Reuse.SUPPORTED;
    }

    @Override
    public KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>[] getDependencies(ItemHolder<ChunkPos, ChunkState, ChunkLoadingContext, ?> holder) {
        final Chunk chunk = holder.getItem().get().chunk();
        if (chunk == null) return genDeps;
        if (chunk.getStatus().isAtLeast(status)) {
            return relativeToAbsoluteDependencies(holder, loadDeps);
        } else {
            // Even after releasing the previous step's references, its tickets pin all these holders until
            // FlowSched flushes the dependency cache. Only neighbours needing a higher status can still block.
            return relativeToAbsoluteDependencies(holder, pinnedSquare(holder, chunk) == null ? genDeps : aboveStarts);
        }
    }

    @Override
    public KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>[] getDependenciesToRemove(ItemHolder<ChunkPos, ChunkState, ChunkLoadingContext, ?> holder) {
        if (this.toRemove == null) return super.getDependenciesToRemove(holder);
        int curDepLen = getCurDepLen(holder);
        if (curDepLen == this.loadDeps.length) return EMPTY_DEPENDENCIES;
        if (curDepLen == this.genDeps.length) {
            final Chunk chunk = holder.getItem().get().chunk();
            if (chunk == null) return EMPTY_DEPENDENCIES;
            if (!chunk.getStatus().isAtLeast(status)) return EMPTY_DEPENDENCIES;
            return relativeToAbsoluteDependencies(holder, toRemove);
        }
        LOGGER.warn("Suspicious dependencies length for VanillaWorldGenerationDelegate with status {} on holder {}", this.status, holder.getKey());
        return super.getDependenciesToRemove(holder);
    }

    @Override
    public KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>[] getDependenciesToAdd(ItemHolder<ChunkPos, ChunkState, ChunkLoadingContext, ?> holder) {
        if (this.toAdd == null) return super.getDependenciesToAdd(holder);
        int curDepLen = getCurDepLen(holder);
        if (curDepLen == this.loadDeps.length) return EMPTY_DEPENDENCIES;
        if (curDepLen == this.genDeps.length) {
            final Chunk chunk = holder.getItem().get().chunk();
            if (chunk == null) return EMPTY_DEPENDENCIES;
            if (!chunk.getStatus().isAtLeast(status)) return EMPTY_DEPENDENCIES;
            return relativeToAbsoluteDependencies(holder, toAdd);
        }
        LOGGER.warn("Suspicious dependencies length for VanillaWorldGenerationDelegate with status {} on holder {}", this.status, holder.getKey());
        return super.getDependenciesToAdd(holder);
    }

    private int getCurDepLen(ItemHolder<ChunkPos, ChunkState, ChunkLoadingContext, ?> holder) {
        final KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>[] curDep = holder.getDependencies(this);
        return curDep.length;
    }

    @Override
    public String toString() {
        return this.status.toString();
    }
}
