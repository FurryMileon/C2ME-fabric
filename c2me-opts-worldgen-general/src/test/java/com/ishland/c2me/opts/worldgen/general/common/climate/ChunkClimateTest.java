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

package com.ishland.c2me.opts.worldgen.general.common.climate;

import com.mojang.datafixers.util.Pair;
import net.minecraft.world.biome.source.util.MultiNoiseUtil;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ChunkClimateTest {
    @Test
    void bothPointAndScalarLookupsRunTheForeignSearch() {
        var zero = new MultiNoiseUtil.ParameterRange(0, 0);
        var box = new MultiNoiseUtil.NoiseHypercube(zero, zero, zero, zero, zero, zero, 0);
        var entries = new MultiNoiseUtil.Entries<>(List.of(Pair.of(box, "vanilla")));
        var point = new MultiNoiseUtil.NoiseValuePoint(0, 0, 0, 0, 0, 0);
        assertEquals("foreign climate search", assertThrows(UnsupportedOperationException.class,
                () -> entries.get(point)).getMessage());
        assertEquals("foreign climate search", assertThrows(UnsupportedOperationException.class,
                () -> ChunkClimate.find(entries, 0, 0, 0, 0, 0, 0, 0)).getMessage());
    }
}
