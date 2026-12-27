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

package com.ishland.c2me.base.common.structs;

import com.google.common.collect.ForwardingList;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtString;

import java.io.DataOutput;
import java.io.IOException;
import java.util.List;

/**
 * Backing list for a chunk's saved ticks. A straight write needs no intermediate compound per tick.
 * The first List operation publishes ordinary mutable tags instead, including for a read: the caller
 * can retain and change any tag it has seen. The writer must then use those tags, not the snapshot.
 */
public final class PackedTicks extends ForwardingList<NbtElement> {
    public record Entry(NbtString id, int x, int y, int z, int delay, int priority) {
        public NbtCompound tag() {
            NbtCompound tag = new NbtCompound();
            tag.put("i", id);
            tag.putInt("x", x);
            tag.putInt("y", y);
            tag.putInt("z", z);
            tag.putInt("t", delay);
            tag.putInt("p", priority);
            return tag;
        }
    }

    // HashMap and Lithium's open-addressed map visit these keys in different orders.
    // Observe the same constructor, insertion order and traversal as the expanded tags.
    private static final String KEY_ORDER = keyOrder();

    private static String keyOrder() {
        var order = new StringBuilder(6);
        new Entry(NbtString.of(""), 0, 0, 0, 0, 0).tag().forEach((key, value) -> order.append(key));
        return order.toString();
    }

    private volatile Entry[] ticks;
    private List<NbtElement> expanded;

    /** Takes ownership of the nonempty array. */
    public PackedTicks(Entry[] ticks) {
        this.ticks = ticks;
    }

    @Override
    protected synchronized List<NbtElement> delegate() {
        if (expanded == null) {
            Entry[] snapshot = ticks;
            List<NbtElement> list = new ObjectArrayList<>(snapshot.length);
            for (Entry tick : snapshot) list.add(tick.tag());
            expanded = list;
            ticks = null;
        }
        return expanded;
    }

    public boolean writeIfPacked(DataOutput out) throws IOException {
        Entry[] snapshot = ticks;
        if (snapshot == null) return false;
        out.writeByte(NbtElement.COMPOUND_TYPE);
        out.writeInt(snapshot.length);
        for (Entry tick : snapshot) {
            for (int i = 0; i < KEY_ORDER.length(); i++) {
                switch (KEY_ORDER.charAt(i)) {
                    case 'p' -> writeInt(out, 'p', tick.priority);
                    case 't' -> writeInt(out, 't', tick.delay);
                    case 'x' -> writeInt(out, 'x', tick.x);
                    case 'y' -> writeInt(out, 'y', tick.y);
                    case 'z' -> writeInt(out, 'z', tick.z);
                    case 'i' -> {
                        out.writeInt(NbtElement.STRING_TYPE << 24 | 1 << 8 | 'i');
                        out.writeUTF(tick.id.value());
                    }
                }
            }
            out.writeByte(0);
        }
        return true;
    }

    private static void writeInt(DataOutput out, char key, int value) throws IOException {
        out.writeInt(NbtElement.INT_TYPE << 24 | 1 << 8 | key);
        out.writeInt(value);
    }
}
