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

package com.ishland.c2me.opts.worldgen.general.mixin.palette;

import com.ishland.c2me.opts.worldgen.general.common.region.PendingTickIndex;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.tick.ChunkTickScheduler;
import net.minecraft.world.tick.OrderedTick;
import net.minecraft.world.tick.Tick;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/** Chunks that are saved before they tick need the original tick list but never query the duplicate index. */
@Mixin(ChunkTickScheduler.class)
public abstract class MixinChunkTickScheduler<T> {
    @Shadow @Final private Set<OrderedTick<?>> queuedTicks;
    @Unique private volatile List<Tick<T>> c2me$unindexed;

    @WrapOperation(method = "<init>(Ljava/util/List;)V", at = @At(value = "INVOKE",
            target = "Ljava/util/List;iterator()Ljava/util/Iterator;"), require = 0, expect = 0)
    private Iterator<Tick<T>> c2me$deferIndex(List<Tick<T>> ticks, Operation<Iterator<Tick<T>>> original) {
        if (((Object) this).getClass() != ChunkTickScheduler.class || !PendingTickIndex.canDefer(ticks)) {
            return original.call(ticks);
        }
        this.c2me$unindexed = ticks;
        return Collections.emptyIterator();
    }

    // Complete the index before any access, including callbacks from unpacking the first tick.
    @Inject(method = {"scheduleTick", "removeTicksIf", "disable"}, at = @At("HEAD"))
    private void c2me$beforeChange(CallbackInfo ci) {
        if (this.c2me$unindexed != null) c2me$index();
    }

    @Inject(method = {"isQueued", "pollNextTick"}, at = @At("HEAD"))
    private void c2me$beforeQuery(CallbackInfoReturnable<?> cir) {
        if (this.c2me$unindexed != null) c2me$index();
    }

    // Scheduling remains owner-confined. Two read-only callers must not race to build the same set.
    @Unique
    private void c2me$index() {
        synchronized (this.queuedTicks) {
            List<Tick<T>> ticks = this.c2me$unindexed;
            if (ticks == null) return;
            for (var tick : ticks) this.queuedTicks.add(OrderedTick.create(tick.type(), tick.pos()));
            this.c2me$unindexed = null;
        }
    }
}
