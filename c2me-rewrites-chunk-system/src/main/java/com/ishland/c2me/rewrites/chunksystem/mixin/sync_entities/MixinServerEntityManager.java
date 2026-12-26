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

package com.ishland.c2me.rewrites.chunksystem.mixin.sync_entities;

import com.ishland.c2me.rewrites.chunksystem.common.NewChunkHolderVanillaInterface;
import com.ishland.c2me.rewrites.chunksystem.common.ducks.SignallingServerEntityManager;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.reactivex.rxjava3.core.Completable;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.server.world.ServerEntityManager;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.entity.EntityTrackingStatus;
import net.minecraft.world.storage.ChunkDataList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Future;
import java.util.function.Consumer;

@Mixin(ServerEntityManager.class)
public abstract class MixinServerEntityManager implements SignallingServerEntityManager {

    @Shadow @Final private LongSet pendingUnloads;
    @Shadow @Final private Long2ObjectMap<?> managedStatuses;
    @Shadow @Final private Long2ObjectMap<EntityTrackingStatus> trackingStatuses;
    @Shadow protected abstract boolean trySave(long pos, Consumer<?> action);
    @Shadow protected abstract void readIfFresh(long pos);
    @Shadow public abstract void loadChunks();
    @Shadow protected abstract boolean unload(long pos);

    @Unique private final LongSet c2me$preparing = new LongOpenHashSet();
    @Unique private final Long2ReferenceOpenHashMap<CompletableFuture<Void>> c2me$reads = new Long2ReferenceOpenHashMap<>();

    // This stage completes after the data has entered vanilla's inbox, before vanilla logs failures.
    @ModifyExpressionValue(method = "scheduleRead", at = @At(value = "INVOKE", target = "Ljava/util/concurrent/CompletableFuture;thenAccept(Ljava/util/function/Consumer;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<Void> rememberRead(CompletableFuture<Void> read, long pos) {
        this.c2me$reads.put(pos, read);
        return read;
    }

    @Inject(method = "loadChunks", at = @At(value = "INVOKE_ASSIGN", target = "Lit/unimi/dsi/fastutil/longs/Long2ObjectMap;put(JLjava/lang/Object;)Ljava/lang/Object;"))
    private void forgetInstalled(CallbackInfo ci, @Local ChunkDataList<?> data) {
        this.c2me$reads.remove(data.getChunkPos().toLong());
    }

    @Override
    public Completable c2me$load(NewChunkHolderVanillaInterface holder, Executor mainExecutor) {
        long pos = holder.getPos().toLong();
        this.readIfFresh(pos);
        CompletableFuture<Void> read = this.c2me$reads.get(pos);
        holder.beginEntityLoad(read != null);
        this.c2me$preparing.add(pos);
        if (read == null) return Completable.complete();
        if (read.state() == Future.State.SUCCESS) {
            this.loadChunks();
            return Completable.complete();
        }
        return Completable.fromCompletionStage(read.handleAsync((unused, failure) -> {
            // A failed entity read is already reported by vanilla. It must not strand the terrain
            // holder or authorize an empty overwrite: leave PENDING intact in that case.
            if (failure == null && this.c2me$reads.get(pos) == read) this.loadChunks();
            return null;
        }, mainExecutor));
    }

    @Inject(method = "updateTrackingStatus(Lnet/minecraft/util/math/ChunkPos;Lnet/minecraft/world/entity/EntityTrackingStatus;)V", at = @At("HEAD"))
    private void trackingChanged(ChunkPos pos, EntityTrackingStatus status, CallbackInfo ci) {
        this.c2me$preparing.remove(pos.toLong());
    }

    // A save may run after the read but before the FULL notification. Save that data
    // without unloading it: HIDDEN here does not mean that an unload was requested.
    @Inject(method = "unload(J)Z", at = @At("HEAD"), cancellable = true)
    private void saveDuringPromotion(long pos, CallbackInfoReturnable<Boolean> cir) {
        if (this.c2me$preparing.contains(pos)) cir.setReturnValue(this.trySave(pos, entity -> {}));
    }

    @ModifyReturnValue(method = "trySave", at = @At("RETURN"))
    private boolean rejectFailedRead(boolean saved, long pos) {
        if (!saved) {
            CompletableFuture<Void> read = this.c2me$reads.get(pos);
            if (read != null && read.state() == Future.State.FAILED) {
                throw new IllegalStateException("Cannot save entities after failed read at " + ChunkPos.fromLong(pos), read.exceptionNow());
            }
        }
        return saved;
    }

    @Override
    public void c2me$unload(long pos) {
        if (!this.pendingUnloads.remove(pos) || this.trackingStatuses.get(pos) != EntityTrackingStatus.HIDDEN) return;
        CompletableFuture<Void> read = this.c2me$reads.get(pos);
        if (read != null && read.isCompletedExceptionally()) {
            // Nothing from this read was installed. Return to FRESH without ever writing an
            // empty replacement. Vanilla will read again before saving any resident entities.
            this.c2me$reads.remove(pos);
            this.managedStatuses.remove(pos);
            return;
        }
        if (!this.unload(pos) && this.trackingStatuses.get(pos) == EntityTrackingStatus.HIDDEN) this.pendingUnloads.add(pos);
    }

    // save(), flush() and the pending queue can all perform the same unload.
    @ModifyReturnValue(method = "unload(J)Z", at = @At("RETURN"))
    private boolean retireUnload(boolean unloaded, long pos) {
        if (unloaded) this.pendingUnloads.remove(pos);
        return unloaded;
    }

}
