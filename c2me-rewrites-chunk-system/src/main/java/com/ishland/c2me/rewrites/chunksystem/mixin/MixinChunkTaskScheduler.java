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

package com.ishland.c2me.rewrites.chunksystem.mixin;

import com.ishland.c2me.rewrites.chunksystem.common.ducks.ChunkTaskSchedulerExtension;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.world.ChunkTaskScheduler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.function.IntSupplier;

@Mixin(ChunkTaskScheduler.class)
public class MixinChunkTaskScheduler implements ChunkTaskSchedulerExtension {

    @Unique
    private volatile boolean c2me$used;

    // Publish before the first enqueue, including while the add is still in
    // the dispatcher. Never reset: an empty queue is not enough to prove idle.
    @WrapMethod(method = "add")
    private void c2me$markUsed(Runnable task, long pos, IntSupplier level, Operation<Void> original) {
        if (!this.c2me$used) this.c2me$used = true;
        original.call(task, pos, level);
    }

    @Override
    public boolean c2me$hasAcceptedTasks() {
        return this.c2me$used;
    }
}
