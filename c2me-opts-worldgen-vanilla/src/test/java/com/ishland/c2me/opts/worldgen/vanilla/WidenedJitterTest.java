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

package com.ishland.c2me.opts.worldgen.vanilla;

import com.ishland.c2me.opts.worldgen.general.mixin.fiddle.BiomeAccessInvoker;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.collection.IdList;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.HeightLimitView;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.BiomeKeys;
import net.minecraft.world.chunk.PaletteProvider;
import net.minecraft.world.chunk.PalettesFactory;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.chunk.UpgradeData;
import net.minecraft.world.gen.GenerationBiomeView;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

// This module loads the general optimizations without their accessor-only test mixin.
class WidenedJitterTest {
    @Test
    void exposedJittersRetainTheirWholeWorldHeightAndSeededOffsets() throws ReflectiveOperationException {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        var plains = BuiltinRegistries.createWorldRegistries().getOrThrow(RegistryKeys.BIOME).getOrThrow(BiomeKeys.PLAINS);
        var biomes = new IdList<RegistryEntry<Biome>>(1);
        biomes.add(plains);
        var palettes = new PalettesFactory(PaletteProvider.forBlockStates(Block.STATE_IDS), Blocks.AIR.getDefaultState(),
                null, plains, PaletteProvider.forNoiseBiomes(biomes), null, PaletteProvider.forBiomes(biomes), null);
        var chunk = new ProtoChunk(new ChunkPos(0, 0), UpgradeData.NO_UPGRADE_DATA,
                HeightLimitView.create(-64, 384), palettes, null);
        long seed = 20261212L;
        var view = new GenerationBiomeView(chunk, (x, y, z) -> plains, seed);
        // The test mod exposes the field only at runtime. getField requires public access.
        var offsets = (double[]) GenerationBiomeView.class.getField("jitters").get(view);
        long mixed = BiomeAccessInvoker.c2me$mixSeed1(seed, 0, -16, 0);
        assertEquals(BiomeAccessInvoker.c2me$latticePointJitter(mixed), offsets[3 * 687]);
        assertEquals(6 * 6 * 98 * 3, offsets.length);
    }
}
