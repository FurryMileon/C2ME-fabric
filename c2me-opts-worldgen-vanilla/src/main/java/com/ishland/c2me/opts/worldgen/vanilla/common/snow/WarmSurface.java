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

package com.ishland.c2me.opts.worldgen.vanilla.common.snow;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.common.region.FeatureReads;
import com.ishland.c2me.opts.worldgen.general.common.region.RegionView;
import com.ishland.c2me.opts.worldgen.general.common.region.SectionData;
import com.ishland.c2me.opts.worldgen.general.mixin.region.BlockPaletteAccess;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.collection.EmptyPaletteStorage;
import net.minecraft.util.collection.PackedIntegerArray;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.noise.CompositeNoiseSampler;
import net.minecraft.util.math.noise.LatticedNoiseSampler;
import net.minecraft.util.math.noise.NoiseSampler;
import net.minecraft.util.math.noise.SimplexNoiseSampler;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.Heightmap;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.BiMapPalette;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.PaletteProvider;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.chunk.SingularPalette;
import net.minecraft.world.gen.feature.FreezeTopLayerFeature;

/** A negative test for the snow and ice pass. Never place blocks speculatively. */
public final class WarmSurface {
    private WarmSurface() {}

    private static final boolean PLAIN = FeatureReads.PLAIN
            && WorldgenMixins.unmodified(FreezeTopLayerFeature.class, "generate")
            & WorldgenMixins.unmodified(ChunkRegion.class, "getTopY", "getBiome", "getSeaLevel")
            & WorldgenMixins.unmodified(ServerWorld.class, "getSeaLevel")
            & WorldgenMixins.unmodified(ProtoChunk.class, "getBiome", "sampleHeightmap", "hasHeightmap", "getOrPopulateHeightmap")
            & WorldgenMixins.unmodified(ChunkSection.class, "getBiome", "getBiomeContainer")
            & WorldgenMixins.unmodified(Heightmap.class, "get", "toIndex")
            // The fluid read Lithium shares with the block read is below the cold check.
            // This shortcut proves that check fails before skipping the method.
            & WorldgenMixins.unmodifiedExcept("net.caffeinemc.mods.lithium.mixin.world.chunk_ticking.spread_ice.BiomeMixin"::equals,
                    Biome.class, "canSetIce")
            & WorldgenMixins.unmodified(Biome.class, "canSetSnow", "doesNotSnow", "getTemperature",
                    "computeTemperature", "getPrecipitation", "hasPrecipitation", "isCold", "<clinit>")
            & WorldgenMixins.unmodified(Biome.TemperatureModifier.class, Biome.TemperatureModifier.NONE.getClass(),
                    Biome.TemperatureModifier.FROZEN.getClass(), NoiseSampler.class, SimplexNoiseSampler.class,
                    LatticedNoiseSampler.class, CompositeNoiseSampler.class)
            & (Biome.TemperatureModifier.values().length == 2);

    public static boolean canSkip(StructureWorldAccess level, BlockPos origin) {
        if (!PLAIN || level.getClass() != ChunkRegion.class || !(level instanceof RegionView view)
                || (origin.getClass() != BlockPos.class && origin.getClass() != BlockPos.Mutable.class)
                || ((origin.getX() | origin.getZ()) & 15) != 0) return false;
        ChunkRegion world = (ChunkRegion) level;
        int cx = origin.getX() >> 4, cz = origin.getZ() >> 4;
        if (world.getCenterPos().x() != cx || world.getCenterPos().z() != cz) return false;
        ProtoChunk chunk = view.c2me$featureChunk(cx, cz);
        if (chunk == null || !chunk.hasHeightmap(Heightmap.Type.MOTION_BLOCKING)) return false;
        Heightmap heights = chunk.getOrPopulateHeightmap(Heightmap.Type.MOTION_BLOCKING);
        if (heights.getClass() != Heightmap.class) return false;
        int sea = world.getSeaLevel();
        int bottom = chunk.getBottomY(), top = chunk.getTopYInclusive();
        int low = top, high = bottom;
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int y = heights.get(x, z);
                low = Math.min(low, y);
                high = Math.max(high, y);
            }
        }
        if (low < bottom || high > top || low > sea + 17) return false;
        for (int i = chunk.getSectionIndex(low), last = chunk.getSectionIndex(high); i <= last; i++) {
            if (!warm(chunk.getSection(i))) return false;
        }
        // Above the vanilla temperature lapse threshold keep the exact
        // position-dependent tests. Ice uses the same biome as snow, one Y lower.
        if (high > sea + 17) {
            BlockPos.Mutable cursor = new BlockPos.Mutable();
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    int y = heights.get(x, z);
                    if (y <= sea + 17) continue;
                    cursor.set(origin.getX() + x, y, origin.getZ() + z);
                    Biome biome = world.getBiome(cursor).value();
                    if (!biome.doesNotSnow(cursor, sea) || !biome.doesNotSnow(cursor.setY(y - 1), sea)) return false;
                }
            }
        }
        return true;
    }

    private static boolean warm(ChunkSection section) {
        if (section.getClass() != ChunkSection.class || !(section.getBiomeContainer() instanceof PalettedContainer<?> biomes)) return false;
        var data = SectionData.snapshot(biomes);
        if (data == null) return false;
        var strategy = ((BlockPaletteAccess) biomes).c2me$blockStrategy();
        if (strategy.getClass().getNestHost() != PaletteProvider.class || strategy.getSideLength() != 16) return false;
        var palette = data.palette();
        var type = palette.getClass();
        if (!(type == SingularPalette.class && data.storage().getClass() == EmptyPaletteStorage.class
                || (SectionData.local(palette) || type == BiMapPalette.class) && data.storage().getClass() == PackedIntegerArray.class)) {
            return false;
        }
        for (int i = 0, size = palette.getSize(); i < size; i++) {
            if (!(palette.get(i) instanceof RegistryEntry<?> entry)
                    || entry.getClass() != RegistryEntry.Reference.class && entry.getClass() != RegistryEntry.Direct.class
                    || !entry.hasKeyAndValue() || !(entry.value() instanceof Biome biome)) return false;
            // Up to sea+17, NONE preserves the base temperature and FROZEN
            // either preserves it or returns 0.2. Both are warm at >= 0.15.
            if (!(biome.getTemperature() >= 0.15F)) return false;
        }
        return true;
    }
}
