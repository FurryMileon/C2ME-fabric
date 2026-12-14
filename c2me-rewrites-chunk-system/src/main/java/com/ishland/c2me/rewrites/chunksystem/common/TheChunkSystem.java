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

import com.ishland.c2me.base.common.scheduler.IVanillaChunkManager;
import com.ishland.c2me.base.common.scheduler.SchedulingManager;
import com.ishland.c2me.base.mixin.access.IServerEntityManager;
import com.ishland.c2me.base.mixin.access.IThreadedAnvilChunkStorage;
import com.ishland.c2me.base.mixin.access.IVersionedChunkStorage;
import com.ishland.c2me.rewrites.chunksystem.common.ducks.EntityReadAhead;
import com.ishland.c2me.rewrites.chunksystem.common.fapi.LifecycleEventInvoker;
import com.ishland.c2me.rewrites.chunksystem.common.structs.ChunkSystemExecutors;
import com.ishland.flowsched.scheduler.ExceptionHandlingAction;
import com.ishland.flowsched.scheduler.ItemHolder;
import com.ishland.flowsched.scheduler.ItemStatus;
import com.ishland.flowsched.scheduler.KeyStatusPair;
import com.ishland.flowsched.scheduler.StatusAdvancingScheduler;
import com.ishland.flowsched.util.Assertions;
import io.reactivex.rxjava3.core.Scheduler;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntMaps;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ChunkHolder;
import net.minecraft.server.world.ChunkLevelType;
import net.minecraft.server.world.ChunkLevels;
import net.minecraft.server.world.ServerChunkLoadingManager;
import net.minecraft.util.collection.BoundedRegionArray;
import net.minecraft.util.crash.CrashReport;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.thread.ThreadExecutor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayDeque;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

public class TheChunkSystem extends StatusAdvancingScheduler<ChunkPos, ChunkState, ChunkLoadingContext, NewChunkHolderVanillaInterface> {

    private final Logger LOGGER;

    private final Long2IntMap managedTickets = Long2IntMaps.synchronize(new Long2IntOpenHashMap());
    private final SchedulingManager schedulingManager;
    private final ServerChunkLoadingManager tacs;

    public TheChunkSystem(ServerChunkLoadingManager tacs) {
        super(TheSpeedyObjectFactory.INSTANCE);
        this.tacs = tacs;
        this.schedulingManager =  ((IVanillaChunkManager) tacs).c2me$getSchedulingManager();
        this.LOGGER = LoggerFactory.getLogger("Chunk System of %s".formatted(((IThreadedAnvilChunkStorage) tacs).getWorld().getRegistryKey().getValue()));
        managedTickets.defaultReturnValue(NewChunkStatus.vanillaLevelToStatus.length - 1);
    }

    @Override
    protected Executor getBackgroundExecutor() {
        return ChunkSystemExecutors.consolidatingBackgroundExecutor;
    }

    @Override
    protected Scheduler getSchedulerBackedByBackgroundExecutor() {
        return ChunkSystemExecutors.consolidatingBackgroundScheduler;
    }

    @Override
    protected ItemStatus<ChunkPos, ChunkState, ChunkLoadingContext> getUnloadedStatus() {
        return NewChunkStatus.NEW;
    }

    @Override
    protected ChunkLoadingContext makeContext(ItemHolder<ChunkPos, ChunkState, ChunkLoadingContext, NewChunkHolderVanillaInterface> holder, ItemStatus<ChunkPos, ChunkState, ChunkLoadingContext> nextStatus, KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>[] dependencies, boolean isUpgrade) {
        Assertions.assertTrue(nextStatus instanceof NewChunkStatus);
        assert nextStatus != null;
        final NewChunkStatus nextStatus1 = (NewChunkStatus) nextStatus;

        return new ChunkLoadingContext(holder, this.tacs, this.schedulingManager, this, dependencies);
    }

    @Override
    protected ExceptionHandlingAction handleTransactionException(ItemHolder<ChunkPos, ChunkState, ChunkLoadingContext, NewChunkHolderVanillaInterface> holder, ItemStatus<ChunkPos, ChunkState, ChunkLoadingContext> nextStatus, boolean isUpgrade, Throwable throwable) {
        if (isUpgrade) {
            LOGGER.error("Error upgrading chunk {} to \"{}\"", holder.getKey(), nextStatus, throwable);
        } else {
            LOGGER.error("Error downgrading chunk {} to \"{}\"", holder.getKey(), nextStatus, throwable);
        }
        try {
            Thread.ofVirtual().start(() -> {
                try {
                    final MinecraftServer server = ((IThreadedAnvilChunkStorage) this.tacs).getWorld().getServer();
                    server.onChunkLoadFailure(throwable, ((IVersionedChunkStorage) this.tacs).invokeGetStorageKey(), holder.getKey());
                } catch (Throwable t) {
                    LOGGER.error("Error firing server chunk load failure handler", t);
                }
                if (Config.crashEagerlyOnError) {
                    try {
                        CrashReport report = CrashReport.create(throwable, "Exception in chunk system");
                        ThreadExecutor.addCrashReport(report);
                    } catch (Throwable t) {
                        LOGGER.error("Error propagating error on crashEagerlyOnError", t);
                    }
                }
            });
        } catch (Throwable t) {
            LOGGER.error("Error launching error handler task", t);
        }
        return ExceptionHandlingAction.MARK_BROKEN;
    }

    @Override
    protected void onItemConstruct(ItemHolder<ChunkPos, ChunkState, ChunkLoadingContext, NewChunkHolderVanillaInterface> holder) {
        super.onItemConstruct(holder);
        holder.getUserData().setPlain(new NewChunkHolderVanillaInterface(this, holder, ((IThreadedAnvilChunkStorage) this.tacs).getWorld(), ((IThreadedAnvilChunkStorage) this.tacs).getLightingProvider(), this.tacs));
        holder.getItem().setPlain(new ChunkState(null, null, null, true));
    }

    @Override
    protected void onItemCreation(ItemHolder<ChunkPos, ChunkState, ChunkLoadingContext, NewChunkHolderVanillaInterface> holder) {
        super.onItemCreation(holder);
    }

    @Override
    protected void onItemRemoval(ItemHolder<ChunkPos, ChunkState, ChunkLoadingContext, NewChunkHolderVanillaInterface> holder) {
        super.onItemRemoval(holder);
    }

    @Override
    protected void onItemUpgrade(ItemHolder<ChunkPos, ChunkState, ChunkLoadingContext, NewChunkHolderVanillaInterface> holder, ItemStatus<ChunkPos, ChunkState, ChunkLoadingContext> statusReached) {
        super.onItemUpgrade(holder, statusReached);
        final NewChunkStatus statusReached1 = (NewChunkStatus) statusReached;
        final NewChunkStatus prevStatus = (NewChunkStatus) statusReached.getPrev();
        if (prevStatus.toChunkLevelType() != statusReached1.toChunkLevelType()) {
            enqueueLevelChange(holder, statusReached1.toChunkLevelType());
        }
    }

    @Override
    protected void onItemDowngrade(ItemHolder<ChunkPos, ChunkState, ChunkLoadingContext, NewChunkHolderVanillaInterface> holder, ItemStatus<ChunkPos, ChunkState, ChunkLoadingContext> statusReached) {
        super.onItemDowngrade(holder, statusReached);
        final NewChunkStatus statusReached1 = (NewChunkStatus) statusReached;
        final NewChunkStatus prevStatus = (NewChunkStatus) statusReached.getNext();
        if (prevStatus.toChunkLevelType() != statusReached1.toChunkLevelType()) {
            enqueueLevelChange(holder, statusReached1.toChunkLevelType());
        }
    }

    private void enqueueLevelChange(ItemHolder<ChunkPos, ChunkState, ChunkLoadingContext, NewChunkHolderVanillaInterface> holder,
                                    ChunkLevelType level) {
        final var storage = (IThreadedAnvilChunkStorage) this.tacs;
        if (Config.syncEntityActivation) {
            var view = holder.getUserData().get();
            var generation = view.generation(level);
            storage.getMainThreadExecutor().execute(() -> publishLevel(view, level, generation));
        } else {
            ChunkPos pos = holder.getKey();
            storage.getMainThreadExecutor().execute(() -> storage.invokeOnChunkStatusChange(pos, level));
        }
    }

    // Server thread only. Tracking is keyed by position, not by holder lifetime.
    // Only walk the active callback stack on reentry; no per-chunk index is needed.
    private NewChunkHolderVanillaInterface publisher;

    private NewChunkHolderVanillaInterface publisherAt(NewChunkHolderVanillaInterface view) {
        for (var active = publisher; active != null; active = active.previousPublisher) {
            if (active.getPos().equals(view.getPos())) return active;
        }
        return null;
    }

    private void publishLevel(NewChunkHolderVanillaInterface view, ChunkLevelType level, CompletableFuture<Void> generation) {
        // A tracking callback can pump the main executor. Queue physical transitions,
        // not publication decisions: a ticket might change during the callback.
        var active = publisherAt(view);
        if (active != null) {
            if (active.nestedLevels == null) active.nestedLevels = new ArrayDeque<>();
            active.nestedLevels.addLast(new NewChunkHolderVanillaInterface.Transition(view, level, generation));
            return;
        }
        final var owner = view;
        owner.previousPublisher = publisher;
        publisher = owner;
        try {
            while (true) {
                view.reachedLevel = level;
                view.reachedFuture = generation;
                reconcileLevel(view, level);
                if (owner.nestedLevels == null || owner.nestedLevels.isEmpty()) break;
                var next = owner.nestedLevels.removeFirst();
                view = next.view();
                level = next.level();
                generation = next.generation();
            }
        } finally {
            publisher = owner.previousPublisher;
            owner.previousPublisher = null;
            owner.nestedLevels = null;
        }
    }

    private void reconcileLevel(NewChunkHolderVanillaInterface view, ChunkLevelType reached) {
        final var storage = (IThreadedAnvilChunkStorage) this.tacs;
        final ChunkPos pos = view.getPos();
        if (reached == ChunkLevelType.INACCESSIBLE) {
            var manager = (IServerEntityManager) storage.getWorld().getEntityManager();
            if (manager.getDataAccess() instanceof EntityReadAhead reads) reads.c2me$discard(pos.toLong());
        } else if (reached.ordinal() >= view.publishedLevel.ordinal()) {
            // Include non-vanilla tickets (e.g. no-tick view distance). Only gate the
            // initial promotion: an already ticking block-only chunk must stay live.
            ChunkLevelType target = view.getLevelType();
            if (target == ChunkLevelType.INACCESSIBLE) return;
            // This intermediate promotion neither starts a read (FULL) nor admits entities.
            if (reached == ChunkLevelType.BLOCK_TICKING && target == ChunkLevelType.ENTITY_TICKING
                    && view.publishedLevel == ChunkLevelType.INACCESSIBLE) return;
            // A 31 -> 32 -> 31 reissue can leave an old promotion in the main queue.
            // The new ticket is not proof that the neighbours are ready again.
            if (reached.ordinal() > view.publishedLevel.ordinal()
                    && (view.reachedFuture != view.generation(reached)
                    || view.reachedFuture.state() != java.util.concurrent.Future.State.SUCCESS)) return;
            if (view.publishedLevel == ChunkLevelType.INACCESSIBLE && target == ChunkLevelType.ENTITY_TICKING && reached != target) {
                if (!Config.lowMemoryMode && reached == ChunkLevelType.FULL) {
                    var manager = (IServerEntityManager) storage.getWorld().getEntityManager();
                    if (!manager.getManagedStatuses().containsKey(pos.toLong()) && manager.getDataAccess() instanceof EntityReadAhead reads) {
                        reads.c2me$prefetch(pos);
                    }
                }
                return;
            }
            if (reached.ordinal() > target.ordinal()) reached = target;
            if (reached == view.publishedLevel) return;
        }
        view.publishedLevel = reached;
        storage.invokeOnChunkStatusChange(pos, reached);
    }

    public ChunkHolder vanillaIf$setLevel(long pos, int level) {
        assert !Thread.holdsLock(this.managedTickets);
        final int oldLevel;
        final NewChunkHolderVanillaInterface vanillaHolder;
        final ChunkHolder ret;

        synchronized (this.managedTickets) {
            oldLevel = this.managedTickets.put(pos, level);
            NewChunkStatus oldStatus = c2me$getDeferredStatusFromVanillaLevel(oldLevel);
            NewChunkStatus newStatus = c2me$getDeferredStatusFromVanillaLevel(level);
            final ChunkPos key = ChunkPos.fromLong(pos);
            if (oldStatus != newStatus) {
                ItemHolder<ChunkPos, ChunkState, ChunkLoadingContext, NewChunkHolderVanillaInterface> holder;
                boolean shouldReturnVanillaHolder;
                if (newStatus != this.getUnloadedStatus()) {
                    holder = this.addTicket(key, TicketTypeExtension.VANILLA_LEVEL, key, newStatus, null);
                    shouldReturnVanillaHolder = true;
                } else {
                    this.managedTickets.remove(pos);
                    holder = this.getHolder(key);
                    shouldReturnVanillaHolder = false;
                }
                Assertions.assertTrue(holder != null, "Holder should be managed by the vanilla interface");
                assert holder != null;
                vanillaHolder = holder.getUserData().get();
                if (!Config.useLegacyScheduling) {
                    vanillaHolder.updateDeferredStatus(NewChunkStatus.fromVanillaLevel(level));
                }

                if (oldStatus != this.getUnloadedStatus()) {
                    this.removeTicket(key, TicketTypeExtension.VANILLA_LEVEL, key, oldStatus);
                }
                ret = shouldReturnVanillaHolder ? vanillaHolder : null;
            } else {
                final ItemHolder<ChunkPos, ChunkState, ChunkLoadingContext, NewChunkHolderVanillaInterface> holder = this.getHolder(key);
                vanillaHolder = holder == null ? null : holder.getUserData().get();
                if (!Config.useLegacyScheduling && vanillaHolder != null) {
                    vanillaHolder.updateDeferredStatus(NewChunkStatus.fromVanillaLevel(level));
                }
                if (newStatus != this.getUnloadedStatus() && vanillaHolder != null) {
                    ret = vanillaHolder;
                } else {
                    ret = null;
                }
            }
        }

        // A 31 -> 32/33 drop or rapid reissue need not cross another physical level.
        // Never run tracking callbacks inline while ticket work is still consolidated.
        if (Config.syncEntityActivation && vanillaHolder != null && vanillaHolder.reachedLevel != vanillaHolder.publishedLevel
                && ChunkLevels.getType(oldLevel) != ChunkLevels.getType(level)) {
            ((IThreadedAnvilChunkStorage) this.tacs).getMainThreadExecutor().send(() -> {
                // A nested physical transition will already reconcile against the new
                // target. Never append an old level after that transition.
                var active = publisherAt(vanillaHolder);
                if (vanillaHolder.reachedLevel != vanillaHolder.publishedLevel
                        && (active == null || active.nestedLevels == null || active.nestedLevels.isEmpty())) {
                    publishLevel(vanillaHolder, vanillaHolder.reachedLevel, vanillaHolder.reachedFuture);
                }
            });
        }

        LifecycleEventInvoker.invokeChunkTicketLevelUpdated(((IThreadedAnvilChunkStorage) this.tacs).getWorld(), pos, oldLevel, level, ret);

        return ret;
    }

    private static NewChunkStatus c2me$getDeferredStatusFromVanillaLevel(int level) {
        NewChunkStatus status = NewChunkStatus.fromVanillaLevel(level);
        if (!Config.useLegacyScheduling) {
            if (status == NewChunkStatus.NEW) {
                return status;
            } else if (status.ordinal() < NewChunkStatus.SERVER_ACCESSIBLE.ordinal()) {
                return NewChunkStatus.DEFERRED;
            } else {
                return status;
            }
        } else {
            return status;
        }
    }

    public int vanillaIf$getManagedLevel(long pos) {
        return this.managedTickets.get(pos);
    }
}
