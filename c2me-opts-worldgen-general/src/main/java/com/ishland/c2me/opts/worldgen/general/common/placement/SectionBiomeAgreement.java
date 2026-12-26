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

package com.ishland.c2me.opts.worldgen.general.common.placement;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.world.BiomeView;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.WorldView;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.GenerationSettings;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.chunk.DebugChunkGenerator;
import net.minecraft.world.gen.chunk.FlatChunkGenerator;
import net.minecraft.world.gen.chunk.NoiseChunkGenerator;
import net.minecraft.world.gen.feature.FeaturePlacementContext;
import net.minecraft.world.gen.feature.PlacedFeature;

import java.util.Arrays;

/** Caches biome masks for the decorated chunk: its palettes are stable during feature placement. */
public final class SectionBiomeAgreement {
    public static final int MIXED = -1, NONE = 0, ALL = 1;
    private static final boolean PLAIN = WorldgenMixins.unmodified(ChunkRegion.class, "getBiome", "getChunk")
            & WorldgenMixins.unmodified(WorldView.class, "getBiome")
            & WorldgenMixins.unmodified(BiomeView.class, "getBiome")
            & WorldgenMixins.unmodified(Chunk.class, "getBiome")
            & WorldgenMixins.unmodified(ProtoChunk.class, "getBiome")
            & WorldgenMixins.unmodified(ChunkSection.class, "getBiome", "getBiomeContainer")
            & WorldgenMixins.unmodified(PalettedContainer.class, "get", "forPaletteElements")
            & WorldgenMixins.unmodified(NoiseChunkGenerator.class, "getGenerationSettings")
            & WorldgenMixins.unmodified(FlatChunkGenerator.class, "getGenerationSettings")
            & WorldgenMixins.unmodified(DebugChunkGenerator.class, "getGenerationSettings")
            & WorldgenMixins.unmodified(GenerationSettings.class, "isFeatureAllowed");

    private boolean opened;
    private ChunkGenerator generator;
    private int chunkX, chunkZ, bottomY, topY;
    private RegistryEntry<?>[] biomes; // Unavailable if the region or palettes cannot use the shortcut.
    private int biomeCount;
    private long[] sections; // Each mask describes which entries in biomes a section may contain.
    private PlacedFeature feature;
    private long allowed;

    /** Mixed sections must resolve the biome at the actual position. */
    public int test(FeaturePlacementContext context, int x, int y, int z) {
        var placed = context.placedFeature().orElse(null);
        // Defer a missing feature to the original filter.
        if (placed == null) return MIXED;
        if (!opened) open(context);
        if (biomes == null || x >> 4 != chunkX || z >> 4 != chunkZ) return MIXED;
        long present = sections[(Math.clamp(y, bottomY, topY) >> 4) - (bottomY >> 4)];
        if (placed != feature) {
            long bits = 0;
            for (int i = 0; i < biomeCount; i++) {
                @SuppressWarnings("unchecked")
                var biome = (RegistryEntry<Biome>) biomes[i];
                if (generator.getGenerationSettings(biome).isFeatureAllowed(placed)) bits |= 1L << i;
            }
            allowed = bits;
            feature = placed;
        }
        long accepted = present & allowed;
        return accepted == present ? ALL : accepted == 0 ? NONE : MIXED;
    }

    private void open(FeaturePlacementContext context) {
        opened = true;
        generator = context.generator();
        var type = generator.getClass();
        if (!PLAIN || context.world().getClass() != ChunkRegion.class || type != NoiseChunkGenerator.class
                && type != FlatChunkGenerator.class && type != DebugChunkGenerator.class) return;
        var region = (ChunkRegion) context.world();
        chunkX = region.getCenterPos().x();
        chunkZ = region.getCenterPos().z();
        var chunk = region.getChunk(chunkX, chunkZ);
        if (chunk.getClass() != ProtoChunk.class) return;
        bottomY = chunk.getBottomY();
        topY = chunk.getTopYInclusive();
        var found = new RegistryEntry<?>[Long.SIZE];
        var masks = new long[chunk.getSectionArray().length];
        for (int i = 0; i < masks.length; i++) {
            var section = chunk.getSectionArray()[i];
            if (section.getClass() != ChunkSection.class) return;
            int index = i;
            boolean[] overflow = {false};
            section.getBiomeContainer().forPaletteElements(biome -> {
                int id = 0;
                while (id < biomeCount && found[id] != biome) id++;
                if (id == biomeCount) {
                    if (id == found.length) {
                        overflow[0] = true;
                        return;
                    }
                    found[biomeCount++] = biome;
                }
                masks[index] |= 1L << id;
            });
            if (overflow[0] || masks[i] == 0) return;
        }
        sections = masks;
        biomes = Arrays.copyOf(found, biomeCount);
    }
}
