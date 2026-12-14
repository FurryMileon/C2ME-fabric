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

import com.ishland.c2me.rewrites.chunksystem.common.ducks.EntityReadAhead;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.ChunkDataList;
import net.minecraft.world.storage.EntityChunkDataAccess;
import net.minecraft.world.storage.VersionedChunkStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

@Mixin(EntityChunkDataAccess.class)
public abstract class MixinEntityChunkDataAccess implements EntityReadAhead {
    @Shadow @Final private VersionedChunkStorage storage;
    @Shadow @Final private LongSet emptyChunks;

    // Only the futures cross threads. No entity is decoded, registered or marked PENDING here.
    @Unique private final Long2ObjectOpenHashMap<CompletableFuture<Optional<NbtCompound>>> c2me$reads = new Long2ObjectOpenHashMap<>();

    @Override
    public void c2me$prefetch(ChunkPos pos) {
        long key = pos.toLong();
        if (c2me$reads.size() >= 256 || emptyChunks.contains(key) || c2me$reads.containsKey(key)) return;
        c2me$reads.put(key, storage.getNbt(pos));
    }

    @Override
    public void c2me$discard(long pos) {
        if (!c2me$reads.isEmpty()) c2me$reads.remove(pos);
    }

    @Inject(method = "writeChunkData", at = @At("HEAD"))
    private void invalidateRead(ChunkDataList<?> data, CallbackInfo ci) {
        c2me$discard(data.getChunkPos().toLong());
    }

    @WrapOperation(method = "readChunkData", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/storage/VersionedChunkStorage;getNbt(Lnet/minecraft/util/math/ChunkPos;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<Optional<NbtCompound>> reuseRead(VersionedChunkStorage storage, ChunkPos pos, Operation<CompletableFuture<Optional<NbtCompound>>> original) {
        var read = c2me$reads.isEmpty() ? null : c2me$reads.remove(pos.toLong());
        if (read == null) return original.call(storage, pos);
        // Only the speculative attempt is optional. The normal async storage read
        // is authoritative and must propagate its own failure without retrying.
        return read.state() == java.util.concurrent.Future.State.SUCCESS ? read
                : read.exceptionallyCompose(failure -> original.call(storage, pos));
    }
}
