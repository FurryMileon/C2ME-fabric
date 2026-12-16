// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.vanilla.common.ceiling;

import java.util.Arrays;
import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.IdMapper;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.Strategy;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Heightmap;

public final class PackedHeightParity {
    private static final Heightmap.Types TYPE = Heightmap.Types.OCEAN_FLOOR_WG;
    private static final int FLOOR = -64;

    private static ProtoChunk chunk() {
        IdMapper<Holder<Biome>> biomes = new IdMapper<>(1);
        Holder<Biome> biome = Holder.direct(null);
        biomes.add(biome);
        var palettes = new PalettedContainerFactory(Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY),
                Blocks.AIR.defaultBlockState(), null, biome, Strategy.createForNoiseBiomes(biomes), null,
                Strategy.createForBiomes(biomes), null);
        return new ProtoChunk(new ChunkPos(0, 0), UpgradeData.EMPTY,
                LevelHeightAccessor.create(FLOOR, 384), palettes, null);
    }

    private static boolean compare(Heightmap map, int x0, int z0, int x1, int z1, int minY, int maxY) {
        boolean expected = false;
        scan:
        for (int x = x0; x <= x1; ++x) {
            for (int z = z0; z <= z1; ++z) {
                int height = map.getFirstAvailable(x, z);
                if (height >= minY && height <= maxY) {
                    expected = true;
                    break scan;
                }
            }
        }
        if (PackedHeightScan.matches(map.getRawData(), x0, z0, x1, z1, FLOOR, minY, maxY) != expected) {
            throw new AssertionError("rectangle [%d,%d]-[%d,%d], heights [%d,%d], vanilla=%b"
                    .formatted(x0, z0, x1, z1, minY, maxY, expected));
        }
        return expected;
    }

    private static void expect(boolean expected, Heightmap map, int minY, int maxY) {
        if (compare(map, 0, 0, 15, 15, minY, maxY) != expected) {
            throw new AssertionError("fixture should have returned " + expected);
        }
    }

    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        ProtoChunk chunk = chunk();
        Heightmap map = chunk.getOrCreateHeightmapUnprimed(TYPE);
        SimpleBitStorage raw = new SimpleBitStorage(9, 256, map.getRawData());

        // Surface uses the same packing and tracks block writes without datapack tags.
        Heightmap surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        BlockPos top = new BlockPos(15, 280, 15);
        expect(false, surface, 281, Integer.MAX_VALUE);
        chunk.setBlockState(top, Blocks.STONE.defaultBlockState(), 0);
        expect(true, surface, 281, 281);
        chunk.setBlockState(top, Blocks.AIR.defaultBlockState(), 0);
        expect(false, surface, 281, Integer.MAX_VALUE);
        expect(false, map, FLOOR + 511, Integer.MAX_VALUE);
        raw.set(255, 511);
        expect(true, map, FLOOR + 511, Integer.MAX_VALUE);
        var replacement = new SimpleBitStorage(9, 256);
        replacement.set(250, 255);
        chunk.setHeightmap(TYPE, replacement.getRaw());
        expect(false, map, FLOOR + 511, Integer.MAX_VALUE);
        expect(true, map, FLOOR + 255, FLOOR + 255);

        // Unused bits in the last word must not look like additional columns.
        Arrays.fill(map.getRawData(), Long.MIN_VALUE);
        map.getRawData()[36] |= -1L << 36;
        expect(false, map, FLOOR + 511, Integer.MAX_VALUE);
        raw.set(5 * 16 + 3, 511);
        raw.set(255, 255);
        for (int x0 = 0; x0 < 16; ++x0) for (int x1 = x0; x1 < 16; ++x1) {
            for (int z0 = 0; z0 < 16; ++z0) for (int z1 = z0; z1 < 16; ++z1) {
                compare(map, x0, z0, x1, z1, FLOOR + 511, Integer.MAX_VALUE);
                compare(map, x0, z0, x1, z1, FLOOR + 255, FLOOR + 255);
                compare(map, x0, z0, x1, z1, FLOOR + 256, FLOOR + 510);
            }
        }

        int[] edges = {Integer.MIN_VALUE, FLOOR - 1, FLOOR, FLOOR + 1, FLOOR + 255, FLOOR + 256,
                FLOOR + 510, FLOOR + 511, FLOOR + 512, Integer.MAX_VALUE};
        Random random = new Random(0x288fc391fbe5L);
        for (int layout = 0; layout < 20; ++layout) {
            for (int i = 0; i < 256; ++i) raw.set(i, random.nextInt(512));
            for (int query = 0; query < 1_000; ++query) {
                int x0 = random.nextInt(16), z0 = random.nextInt(16);
                int x1 = random.nextInt(x0, 16), z1 = random.nextInt(z0, 16);
                int lo = query % 2 == 0 ? edges[random.nextInt(edges.length)] : FLOOR + random.nextInt(512);
                int hi = query % 3 == 0 ? edges[random.nextInt(edges.length)] : lo;
                compare(map, x0, z0, x1, z1, lo, hi);
            }
        }
        System.out.println("Packed height search matches vanilla 26.4 heightmaps, including live writes and refresh.");
    }
}
