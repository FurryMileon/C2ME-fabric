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

package com.ishland.c2me.threading.lighting.mixin.vanilla_engine;

import com.ishland.c2me.base.common.scheduler.ISyncLoadManager;
import com.ishland.c2me.threading.lighting.DeferringLighting;
import com.ishland.c2me.threading.lighting.EngineSplit;
import com.ishland.c2me.threading.lighting.LightPaths;
import com.ishland.c2me.threading.lighting.SplitLightingProvider;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import it.unimi.dsi.fastutil.objects.ObjectList;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.world.ServerLightingProvider;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.thread.SimpleConsecutiveExecutor;
import net.minecraft.world.chunk.light.LightingProvider;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLightingProvider.class)
public abstract class MixinSplitServerLighting extends LightingProvider implements SplitLightingProvider {
    @Shadow @Final private ObjectList<?> pendingTasks;

    @Unique private EngineSplit c2me$split;

    private MixinSplitServerLighting() {
        super(null, false, false);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void c2me$createSplit(CallbackInfo ci) {
        if (this.blockLightProvider != null && this.skyLightProvider != null && this.world instanceof ServerWorld level) {
            final String dimension = level.getRegistryKey().getValue().toUnderscoreSeparatedString();
            this.c2me$split = new EngineSplit("Block light - " + dimension);
        }
    }

    @WrapOperation(method = "runTasks", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/chunk/light/LightingProvider;doLightUpdates()I"))
    private int c2me$updateEnginesTogether(ServerLightingProvider self, Operation<Integer> original) {
        // Only PRE_UPDATE tasks hand their calls over: POST_UPDATE tasks expect them done when they return.
        ((DeferringLighting) this).c2me$deferBlockLight(null);
        if (this.c2me$split != null) {
            final int count = this.c2me$split.run(this.blockLightProvider, this.skyLightProvider);
            if (count >= 0) return count;
        }
        return original.call(self);
    }

    @WrapMethod(method = "runTasks")
    private void c2me$handOverBlockLight(Operation<Void> original) {
        final EngineSplit split = this.c2me$split;
        // Small batches are not worth waking the thread for.
        if (split == null || !LightPaths.HANDOVER || this.pendingTasks.size() < 32) {
            original.call();
            return;
        }
        split.begin();
        ((DeferringLighting) this).c2me$deferBlockLight(split);
        try {
            original.call();
        } finally {
            ((DeferringLighting) this).c2me$deferBlockLight(null);
            split.end();
        }
    }

    // Every batch publishes a copy of both section maps, so batches follow each other at most this often.
    @Unique private static final long BATCH_INTERVAL = TimeUnit.MILLISECONDS.toNanos(4);

    @Unique private volatile long c2me$ranAt = System.nanoTime() - BATCH_INTERVAL;
    @Unique private final AtomicBoolean c2me$deferredTick = new AtomicBoolean();
    @Unique private volatile boolean c2me$draining;

    @Shadow @Final private SimpleConsecutiveExecutor processor;
    @Shadow public abstract void tick();
    @Shadow private void runTasks() {
        throw new AssertionError();
    }

    @Inject(method = "runTasks", at = @At("HEAD"))
    private void c2me$noteBatch(CallbackInfo ci) {
        this.c2me$ranAt = System.nanoTime();
    }

    @WrapMethod(method = "tick")
    private void c2me$gatherTasks(Operation<Void> original) {
        final long wait = this.c2me$ranAt + BATCH_INTERVAL - System.nanoTime();
        if (wait <= 0 || !LightPaths.SPLIT || this.c2me$split == null || this.c2me$draining
                || this.pendingTasks.isEmpty() && !this.hasUpdates()
                || this.world instanceof ServerWorld level
                        && ((ISyncLoadManager) level.getChunkManager()).getCurrentSyncLoad() != null) {
            original.call();
        } else if (this.c2me$deferredTick.compareAndSet(false, true)) {
            CompletableFuture.delayedExecutor(wait, TimeUnit.NANOSECONDS, Runnable::run).execute(() -> {
                this.processor.send(() -> {
                    this.c2me$deferredTick.set(false);
                    this.tick();
                });
            });
        }
    }

    @Override
    public void c2me$drain() {
        // A closed executor takes tasks and never runs them: waiting for one again would not end.
        if (this.c2me$draining) return;
        this.c2me$draining = true;
        // As many batches as vanilla's 1000 tasks each need, on the light thread.
        while (CompletableFuture.supplyAsync(() -> {
            if (this.pendingTasks.isEmpty()) return false;
            this.runTasks();
            return true;
        }, this.processor::send).join()) {
        }
    }

    @Override
    public void c2me$closeSplit() {
        if (this.c2me$split != null) {
            this.c2me$split.close();
        }
    }
}
