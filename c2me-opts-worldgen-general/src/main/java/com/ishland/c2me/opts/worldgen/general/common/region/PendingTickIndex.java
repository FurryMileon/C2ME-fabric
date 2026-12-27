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

package com.ishland.c2me.opts.worldgen.general.common.region;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.tick.ChunkTickScheduler;
import net.minecraft.world.tick.OrderedTick;
import net.minecraft.world.tick.Tick;

import java.util.List;
import java.util.Set;

/** Which saved ticks can be indexed later without observing a change in the key or invoking mod code? */
public final class PendingTickIndex {
    private static final boolean PLAIN = WorldgenMixins.privateStorage(ChunkTickScheduler.class, Set.class)
            && WorldgenMixins.unmodified(Tick.class, OrderedTick.class, OrderedTick.HASH_STRATEGY.getClass())
            && WorldgenMixins.unmodified(BlockPos.class, "toImmutable", "hashCode", "equals");

    private static final ClassValue<Boolean> IDENTITY_HASH = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod("hashCode").getDeclaringClass() == Object.class;
            } catch (ReflectiveOperationException | SecurityException | LinkageError unavailable) {
                return false;
            }
        }
    };

    private PendingTickIndex() {}

    public static boolean canDefer(List<?> ticks) {
        // SimpleTickScheduler passes a List.copyOf snapshot. Do not even call size on arbitrary lists.
        if (!PLAIN || ticks.getClass() != List.of().getClass() || ticks.isEmpty()) return false;
        Object previous = null;
        for (Object value : ticks) {
            if (!(value instanceof Tick<?> tick) || tick.pos() == null || tick.pos().getClass() != BlockPos.class) return false;
            Object type = tick.type();
            if (type == null || type != previous && !IDENTITY_HASH.get(type.getClass())) return false;
            previous = type;
        }
        return true;
    }
}
