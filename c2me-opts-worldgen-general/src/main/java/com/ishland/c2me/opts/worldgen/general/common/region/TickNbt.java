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

import com.ishland.c2me.base.common.structs.PackedTicks;
import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.mojang.serialization.Codec;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtInt;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtString;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.tick.Tick;
import net.minecraft.world.tick.TickPriority;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Builds what the chunk tick codecs write. The first tick of each type is compared with the codec itself. */
public final class TickNbt {
    private TickNbt() {}

    private static final boolean PLAIN = WorldgenMixins.unmodified(NbtCompound.class, NbtList.class,
            NbtString.class, NbtInt.class, Tick.class, TickPriority.class, NbtOps.class);

    /** Null when the value has to go through the codec. */
    public static <T> @Nullable NbtList encode(Codec<T> codec, T value) {
        if (!PLAIN || !(value instanceof List<?> ticks)) return null;
        if (ticks.isEmpty()) return new NbtList();
        PackedTicks.Entry[] entries = new PackedTicks.Entry[ticks.size()];
        int i = 0;
        for (Object element : ticks) {
            if (!(element instanceof Tick<?> tick)) return null;
            if (!(tick.type() instanceof SavedTagHolder holder)) return null;
            NbtElement id = holder.c2me$savedTag();
            if (id == null) {
                id = probe(codec, tick.type());
                if (id == null) return null;
                holder.c2me$savedTag(id); // Only an id whose encoding matched.
            }
            if (!(id instanceof NbtString name)) return null;
            BlockPos pos = tick.pos();
            entries[i++] = new PackedTicks.Entry(name, pos.getX(), pos.getY(), pos.getZ(),
                    tick.delay(), tick.priority().getIndex());
        }
        return new NbtList(new PackedTicks(entries));
    }

    @SuppressWarnings("unchecked")
    private static <T> @Nullable NbtElement probe(Codec<T> codec, Object type) {
        BlockPos pos = new BlockPos(1, 2, 3);
        T single = (T) List.of(new Tick<>(type, pos, 4, TickPriority.LOW));
        if (codec.encodeStart(NbtOps.INSTANCE, single).result().orElse(null) instanceof NbtList list
                && list.size() == 1 && list.get(0) instanceof NbtCompound encoded) {
            NbtElement id = encoded.get("i");
            if (id instanceof NbtString name && encoded.equals(
                    new PackedTicks.Entry(name, 1, 2, 3, 4, TickPriority.LOW.getIndex()).tag())) return id;
        }
        return null;
    }
}
