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

package com.ishland.c2me.rewrites.chunksystem.mixin.fixes;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.server.world.ServerEntityManager;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.entity.EntityTrackingStatus;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerEntityManager.class)
public abstract class MixinServerEntityManager {

    @Mutable
    @Shadow @Final private LongSet pendingUnloads;

    @Shadow protected abstract boolean unload(long chunkPos);

    @Shadow @Final private Long2ObjectMap<EntityTrackingStatus> trackingStatuses;

    // A pending read makes unload return false. Wake it on actual delivery
    // instead of polling every tick, including forever after an I/O error.
    @ModifyExpressionValue(method = "loadChunks", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/storage/ChunkDataList;getChunkPos()Lnet/minecraft/util/math/ChunkPos;"))
    private ChunkPos retryHiddenChunk(ChunkPos pos) {
        long key = pos.toLong();
        if (this.trackingStatuses.get(key) == EntityTrackingStatus.HIDDEN) this.pendingUnloads.add(key);
        return pos;
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void replacePendingUnloads(CallbackInfo ci) {
        this.pendingUnloads = new LongLinkedOpenHashSet(this.pendingUnloads);
    }

    /**
     * @author ishland
     * @reason use alternative method for unloading
     */
    @Overwrite
    private void unloadChunks() {
        LongSet pendingUnloads = this.pendingUnloads;
        if (!(pendingUnloads instanceof LongLinkedOpenHashSet)) {
            // set is replaced by someone else, replace it again
            pendingUnloads = this.pendingUnloads = new LongLinkedOpenHashSet(pendingUnloads);
        }

        LongLinkedOpenHashSet queue = (LongLinkedOpenHashSet) pendingUnloads;
        while (!queue.isEmpty()) this.unload(queue.removeFirstLong());
    }

}
