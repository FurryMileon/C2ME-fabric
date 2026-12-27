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

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackedTicksTest {
    @Test
    void directWriteMatchesOrdinaryTagsAndNeverHidesEditsMadeThroughARead() throws IOException {
        PackedTicks ticks = new PackedTicks(new PackedTicks.Entry[] {
                new PackedTicks.Entry(NbtString.of("minecraft:oak_leaves"), -1025, -64, 7, 2, -3),
                new PackedTicks.Entry(NbtString.of("minecraft:water"), 256, 80, -17, 12, 1)
        });
        NbtList saved = new NbtList(ticks);
        NbtList ordinary = new NbtList();
        ordinary.add(tick("minecraft:oak_leaves", -1025, -64, 7, 2, -3));
        ordinary.add(tick("minecraft:water", 256, 80, -17, 12, 1));
        ByteArrayOutputStream actual = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(actual);
        assertTrue(ticks.writeIfPacked(out));
        assertArrayEquals(bytes(ordinary), actual.toByteArray());

        NbtCompound exposed = (NbtCompound) saved.get(1);
        exposed.putInt("t", 95);
        ((NbtCompound) ordinary.get(1)).putInt("t", 95);
        actual.reset();
        assertFalse(ticks.writeIfPacked(out));
        saved.write(out);
        assertArrayEquals(bytes(ordinary), actual.toByteArray());
    }

    private static NbtCompound tick(String name, int x, int y, int z, int delay, int priority) {
        NbtCompound tag = new NbtCompound();
        tag.putString("i", name);
        tag.putInt("x", x);
        tag.putInt("y", y);
        tag.putInt("z", z);
        tag.putInt("t", delay);
        tag.putInt("p", priority);
        return tag;
    }

    private static byte[] bytes(NbtList list) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        list.write(new DataOutputStream(bytes));
        return bytes.toByteArray();
    }
}
