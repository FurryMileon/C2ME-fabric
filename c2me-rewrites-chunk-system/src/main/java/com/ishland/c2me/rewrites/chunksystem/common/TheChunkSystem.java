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
import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.base.mixin.access.IThreadedAnvilChunkStorage;
import com.ishland.c2me.base.mixin.access.IVersionedChunkStorage;
import com.ishland.c2me.rewrites.chunksystem.common.ducks.ChunkTaskSchedulerExtension;
import com.ishland.c2me.rewrites.chunksystem.common.fapi.LifecycleEventInvoker;
import com.ishland.c2me.rewrites.chunksystem.common.structs.ChunkSystemExecutors;
import com.ishland.flowsched.scheduler.ExceptionHandlingAction;
import com.ishland.flowsched.scheduler.ItemHolder;
import com.ishland.flowsched.scheduler.ItemStatus;
import com.ishland.flowsched.scheduler.KeyStatusPair;
import com.ishland.flowsched.scheduler.StatusAdvancingScheduler;
import com.ishland.flowsched.util.Assertions;
import io.reactivex.rxjava3.core.Scheduler;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.SharedConstants;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ChunkHolder;
import net.minecraft.server.world.ChunkLevels;
import net.minecraft.server.world.ChunkTaskScheduler;
import net.minecraft.server.world.LevelPrioritizedQueue;
import net.minecraft.server.world.ServerChunkLoadingManager;
import net.minecraft.util.crash.CrashReport;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.thread.ConsecutiveExecutor;
import net.minecraft.util.thread.PrioritizedConsecutiveExecutor;
import net.minecraft.util.thread.TaskQueue;
import net.minecraft.util.thread.ThreadExecutor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.Executor;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

public class TheChunkSystem extends StatusAdvancingScheduler<ChunkPos, ChunkState, ChunkLoadingContext, NewChunkHolderVanillaInterface> {

    private static final boolean VANILLA_PRIORITIES = !SharedConstants.DEBUG_VERBOSE_SERVER_EVENTS
            && WorldgenMixins.unmodifiedIncludingAdditions(ChunkTaskScheduler.class)
            && WorldgenMixins.unmodified(LevelPrioritizedQueue.class, ConsecutiveExecutor.class,
                    PrioritizedConsecutiveExecutor.class, TaskQueue.Prioritized.class, TaskQueue.PrioritizedTask.class);

    private static final IntSupplier[] constantSuppliers;
    private static final IntConsumer noopConsumer = _ -> {};

    static {
        IntSupplier[] suppliers = new IntSupplier[ChunkLevels.INACCESSIBLE + 1];
        for (int i = 0; i < suppliers.length; i ++) {
            int finalI = i;
            suppliers[i] = () -> finalI;
        }
        constantSuppliers = suppliers;
    }

    private static int clampLevel(int level) {
        return Math.clamp(level, 0, constantSuppliers.length - 1);
    }

    private final Logger LOGGER;

    // A VANILLA_LEVEL ticket pins this holder until we remove the ticket.
    // Neighbouring levels often map to the same DEFERRED ticket: don't go
    // back through FlowSched's shared holder table for every such change.
    private static final class ManagedTicket {
        int level = NewChunkStatus.vanillaLevelToStatus.length - 1;
        NewChunkHolderVanillaInterface holder;
    }

    private final Long2ObjectOpenHashMap<ManagedTicket> managedTickets = new Long2ObjectOpenHashMap<>();
    private final SchedulingManager schedulingManager;
    private final ServerChunkLoadingManager tacs;

    long entityPass;
    volatile long completedEntityPass;

    public void beginEntityPass() {
        entityPass++;
    }

    public void finishEntityPass() {
        completedEntityPass = entityPass;
    }

    public TheChunkSystem(ServerChunkLoadingManager tacs) {
        super(TheSpeedyObjectFactory.INSTANCE);
        this.tacs = tacs;
        this.schedulingManager =  ((IVanillaChunkManager) tacs).c2me$getSchedulingManager();
        this.LOGGER = LoggerFactory.getLogger("Chunk System of %s".formatted(((IThreadedAnvilChunkStorage) tacs).getWorld().getRegistryKey().getValue()));
        this.managedTickets.defaultReturnValue(new ManagedTicket());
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
            final var storage = (IThreadedAnvilChunkStorage) this.tacs;
            if (Config.syncEntityManager && statusReached1 == NewChunkStatus.ENTITY_TICKING) {
                final var view = holder.getUserData().get();
                final var generation = holder.getFutureForStatus0(statusReached1);
                storage.getMainThreadExecutor().execute(() -> {
                    view.onInitialEntityTicking(generation);
                    storage.invokeOnChunkStatusChange(view.getPos(), statusReached1.toChunkLevelType());
                });
            } else {
                storage.getMainThreadExecutor().execute(() -> storage.invokeOnChunkStatusChange(holder.getKey(), statusReached1.toChunkLevelType()));
            }
        }
    }

    @Override
    protected void onItemDowngrade(ItemHolder<ChunkPos, ChunkState, ChunkLoadingContext, NewChunkHolderVanillaInterface> holder, ItemStatus<ChunkPos, ChunkState, ChunkLoadingContext> statusReached) {
        super.onItemDowngrade(holder, statusReached);
        final NewChunkStatus statusReached1 = (NewChunkStatus) statusReached;
        final NewChunkStatus prevStatus = (NewChunkStatus) statusReached.getNext();
        // With synchronization enabled, ServerAccessible hides the chunk before releasing its dependencies.
        if (Config.syncEntityManager && prevStatus == NewChunkStatus.SERVER_ACCESSIBLE) return;
        if (prevStatus.toChunkLevelType() != statusReached1.toChunkLevelType()) {
            ((IThreadedAnvilChunkStorage) this.tacs).getMainThreadExecutor().execute(
                    () -> ((IThreadedAnvilChunkStorage) this.tacs).invokeOnChunkStatusChange(holder.getKey(), statusReached1.toChunkLevelType()));
        }
    }

    public ChunkHolder vanillaIf$setLevel(long pos, int level) {
        assert !Thread.holdsLock(this.managedTickets);
        final int oldLevel;
        final ChunkHolder ret;
        final ChunkPos key = ChunkPos.fromLong(pos);

        synchronized (this.managedTickets) {
            ManagedTicket ticket = this.managedTickets.computeIfAbsent(pos, ignored -> new ManagedTicket());
            oldLevel = ticket.level;
            ticket.level = level;
            NewChunkStatus oldStatus = c2me$getDeferredStatusFromVanillaLevel(oldLevel);
            NewChunkStatus newStatus = c2me$getDeferredStatusFromVanillaLevel(level);
            boolean changed = oldStatus != newStatus;
            boolean loading = newStatus != this.getUnloadedStatus();

            if (changed) {
                if (loading) {
                    ticket.holder = this.addTicket(key, TicketTypeExtension.VANILLA_LEVEL, key, newStatus, null).getUserData().get();
                } else {
                    this.managedTickets.remove(pos);
                }
            }

            NewChunkHolderVanillaInterface view = ticket.holder;
            if (view == null) {
                // A redundant unload can still have a holder pinned by a neighbour.
                var holder = this.getHolder(key);
                if (holder != null) view = holder.getUserData().get();
            }
            Assertions.assertTrue(!changed || view != null, "Holder should be managed by the vanilla interface");
            if (view != null) {
                // The same holder can survive 31 -> no ticket -> 32 during I/O. Even
                // when returning null to vanilla there may never be a physical downgrade.
                if (changed && Config.syncEntityManager && oldStatus == NewChunkStatus.ENTITY_TICKING) {
                    view.cancelInitialActivation();
                }
                if (!Config.useLegacyScheduling) {
                    view.updateDeferredStatus(NewChunkStatus.fromVanillaLevel(level));
                }
                view.setCompletedLevel(clampLevel(level));
            }
            if (changed && oldStatus != this.getUnloadedStatus()) {
                this.removeTicket(key, TicketTypeExtension.VANILLA_LEVEL, key, oldStatus);
            }
            ret = loading ? view : null;
        }

        LifecycleEventInvoker.invokeChunkTicketLevelUpdated(((IThreadedAnvilChunkStorage) this.tacs).getWorld(), pos, oldLevel, level, ret);

        updatePriority(((IThreadedAnvilChunkStorage) this.tacs).getWorldGenScheduler(), key, oldLevel, level);
        updatePriority(((IThreadedAnvilChunkStorage) this.tacs).getLightScheduler(), key, oldLevel, level);

        return ret;
    }

    static void updatePriority(ChunkTaskScheduler scheduler, ChunkPos pos, int oldLevel, int level) {
        // Vanilla moves existing tasks; it does not store a level for future tasks.
        // FlowSched bypasses the worldgen queue, and some light engines bypass theirs.
        // Skip only our own constant supplier/no-op callback, never a holder update.
        if (VANILLA_PRIORITIES && scheduler.getClass() == ChunkTaskScheduler.class
                && !((ChunkTaskSchedulerExtension) scheduler).c2me$hasAcceptedTasks()) return;
        scheduler.updateLevel(pos, constantSuppliers[clampLevel(oldLevel)], clampLevel(level), noopConsumer);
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
        synchronized (this.managedTickets) {
            return this.managedTickets.get(pos).level;
        }
    }
}
