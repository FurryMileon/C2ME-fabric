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

package com.ishland.c2me.opts.chunkio.mixin;

import com.ishland.c2me.base.common.theinterface.IDirectStorage;
import com.ishland.c2me.base.common.util.PendingNbt;
import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.base.mixin.access.IVersionedChunkStorage;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerChunkLoadingManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

@Mixin(ServerChunkLoadingManager.class)
public class MixinAutosave {

    @Unique
    private static final boolean c2me$vanillaSave = WorldgenMixins.unmodified(ServerChunkLoadingManager.class, "save", "set");

    // Share only within this invocation; do not capture a local that a mod may have removed.
    @ModifyExpressionValue(method = "save(Lnet/minecraft/world/chunk/Chunk;)Z", at = @At(value = "INVOKE", target = "Ljava/util/concurrent/CompletableFuture;supplyAsync(Ljava/util/function/Supplier;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"), require = 0)
    private CompletableFuture<NbtCompound> c2me$rememberSave(CompletableFuture<NbtCompound> future,
            @Share("autosave") LocalRef<CompletableFuture<NbtCompound>> serialized) {
        serialized.set(future);
        return future;
    }

    @ModifyArg(method = "save(Lnet/minecraft/world/chunk/Chunk;)Z", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/world/ServerChunkLoadingManager;set(Lnet/minecraft/util/math/ChunkPos;Ljava/util/function/Supplier;)Ljava/util/concurrent/CompletableFuture;"), index = 1, require = 0)
    private Supplier<NbtCompound> c2me$passFuture(Supplier<NbtCompound> supplier,
            @Share("autosave") LocalRef<CompletableFuture<NbtCompound>> serialized) {
        if (c2me$vanillaSave && serialized.get() != null && getClass() == (Class<?>) ServerChunkLoadingManager.class
                && ((IVersionedChunkStorage) this).getWorker() instanceof IDirectStorage) {
            return new PendingNbt(serialized.get());
        }
        return supplier;
    }
}
