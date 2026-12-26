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

package com.ishland.c2me.rewrites.chunksystem.common.dependencies;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.rewrites.chunksystem.common.ChunkLoadingContext;
import com.ishland.c2me.rewrites.chunksystem.common.ChunkState;
import com.ishland.c2me.rewrites.chunksystem.common.Config;
import com.ishland.c2me.rewrites.chunksystem.common.NewChunkStatus;
import com.ishland.c2me.rewrites.chunksystem.common.statuses.VanillaWorldGenerationDelegate;
import com.ishland.flowsched.scheduler.ItemHolder;
import com.ishland.flowsched.scheduler.ItemStatus;
import com.ishland.flowsched.scheduler.KeyStatusPair;
import net.minecraft.util.math.ChunkPos;

import java.lang.reflect.Modifier;

/**
 * The table is thread-confined. Its values escape to holders, but are never mutated,
 * even on eviction. Arrays, tickets and futures belong to the individual request.
 */
public final class NeighborValues {
    private static final int CAPACITY = 4096;
    private static final ThreadLocal<NeighborValues> LOCAL = ThreadLocal.withInitial(NeighborValues::new);
    private static final boolean PLAIN = stockLayout();
    @SuppressWarnings("unchecked")
    private final KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>[] slots = new KeyStatusPair[CAPACITY];

    private NeighborValues() {}

    private static boolean stockLayout() {
        try {
            return WorldgenMixins.unmodified(ChunkPos.class, KeyStatusPair.class, NewChunkStatus.class, ItemHolder.class)
                    && twoFinalFields(ChunkPos.class, int.class, int.class)
                    && twoFinalFields(KeyStatusPair.class, Object.class, ItemStatus.class);
        } catch (LinkageError | SecurityException | TypeNotPresentException unavailable) {
            return false;
        }
    }

    private static boolean twoFinalFields(Class<?> type, Class<?> a, Class<?> b) {
        if (!Modifier.isFinal(type.getModifiers())) return false;
        int fields = 0;
        for (var field : type.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) continue;
            if (!Modifier.isFinal(field.getModifiers())) return false;
            if (field.getType() == a && (fields & 1) == 0) fields |= 1;
            else if (field.getType() == b && (fields & 2) == 0) fields |= 2;
            else return false;
        }
        return fields == 3;
    }

    public static NeighborValues forRequest(ItemHolder<?, ?, ?, ?> holder, int count) {
        if (!PLAIN || Config.lowMemoryMode || count < 4 || holder.getClass() != ItemHolder.class
                || Thread.currentThread().isVirtual()) return null;
        return LOCAL.get();
    }

    private static boolean matches(KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext> saved,
                                   int x, int z, ItemStatus<ChunkPos, ChunkState, ChunkLoadingContext> status) {
        return saved != null && saved.status() == status && saved.key().x() == x && saved.key().z() == z;
    }

    public KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext> at(int x, int z,
            ItemStatus<ChunkPos, ChunkState, ChunkLoadingContext> status) {
        if (status == NewChunkStatus.DISK || (status != null && status.getClass() == VanillaWorldGenerationDelegate.class)) {
            int id = status.ordinal();
            if (Integer.compareUnsigned(id, NewChunkStatus.ALL_STATUSES.length) < 0 && NewChunkStatus.ALL_STATUSES[id] == status) {
                // Generation steps enumerate Z in the inner loop. Adjacent columns
                // stay near each other; the full coordinates still decide a hit.
                int i = (((z & 63) | (x << 6)) ^ (id * 0x9e37)) & (CAPACITY - 1);
                var saved = slots[i];
                if (matches(saved, x, z, status)) return saved;
                return slots[i] = new KeyStatusPair<>(new ChunkPos(x, z), status);
            }
        }
        return new KeyStatusPair<>(new ChunkPos(x, z), status);
    }
}
