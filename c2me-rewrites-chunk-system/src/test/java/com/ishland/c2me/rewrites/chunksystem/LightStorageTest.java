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

package com.ishland.c2me.rewrites.chunksystem;

import net.minecraft.world.chunk.light.BlockLightStorage;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class LightStorageTest {
    @Test
    void replacedSectionStatusNeedsNoVanillaPaddingCalls() {
        class Storage extends BlockLightStorage {
            Storage() { super(null); }

            void ready(boolean ready) { setSectionStatus(0L, !ready); }
        }
        var storage = new Storage();
        storage.ready(true);
        assertEquals(11, storage.getLightSection(0L).get(0, 0, 0));
        storage.ready(false);
        assertNull(storage.getLightSection(0L));
    }
}
