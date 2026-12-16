// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.general.common.fiddle;

import java.lang.reflect.Field;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.IdMapper;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.CachedChunkBiomeResolver;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.Strategy;
import net.minecraft.world.level.chunk.UpgradeData;

public final class VanillaParity {
    private VanillaParity() {
    }

    private static int check(Field fiddleField, long seed, int chunkX, int minY, int chunkZ, int height)
            throws ReflectiveOperationException {
        final int ySize = height / 4 + 2;
        final int minQuartX = chunkX * 4 - 1;
        final int minQuartY = minY / 4 - 1;
        final int minQuartZ = chunkZ * 4 - 1;
        final IdMapper<Holder<Biome>> holders = new IdMapper<>(6 * 6 * ySize);
        for (int i = 0; i < 6 * 6 * ySize; i++) holders.add(Holder.direct(null));
        final var biomeStrategy = Strategy.createForBiomes(holders);
        final var factory = new PalettedContainerFactory(Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY),
                Blocks.AIR.defaultBlockState(), null, holders.byId(0), Strategy.createForNoiseBiomes(holders), null,
                biomeStrategy, null);
        final var chunk = new ProtoChunk(new ChunkPos(chunkX, chunkZ), UpgradeData.EMPTY,
                LevelHeightAccessor.create(minY, height), factory, null);
        final var resolver = new CachedChunkBiomeResolver(chunk,
                (x, y, z) -> holders.byId(((x - minQuartX) * 6 + z - minQuartZ) * ySize + y - minQuartY), seed);
        final double[] fiddle = (double[]) fiddleField.get(resolver);
        final int xStart = 16 * chunkX;
        final int zStart = 16 * chunkZ;
        int checked = 0;
        for (int sectionY : new int[]{minY, minY + ((height / 16) / 2) * 16, minY + height - 16}) {
            for (int x = xStart; x < xStart + 16; x++) {
                final int qx = ((x - 2) >> 2) - minQuartX;
                for (int z = zStart; z < zStart + 16; z++) {
                    final int qz = ((z - 2) >> 2) - minQuartZ;
                    for (int y = sectionY; y < sectionY + 16;) {
                        final int qy = ((y - 2) >> 2) - minQuartY;
                        final int base = (qx * 6 + qz) * ySize + qy;
                        final int fy = (y - 2) & 3;
                        final int samples = Math.min(4 - fy, sectionY + 16 - y);
                        int winners = CachedBiomeFiddle.nearestColumn(fiddle, base, ySize,
                                ((x - 2) & 3) * 0.25, fy * 0.25, ((z - 2) & 3) * 0.25, samples == 4);
                        for (int i = 0; i < samples; i++) {
                            final int corner = winners & 7;
                            final int index = base + (corner >> 2) * 6 * ySize + (corner & 1) * ySize + ((corner >> 1) & 1);
                            if (resolver.getBiome(x, y + i, z) != holders.byId(index)) {
                                throw new AssertionError("Vanilla mismatch at " + x + "," + (y + i) + "," + z);
                            }
                            winners >>>= 3;
                            checked++;
                        }
                        y += samples;
                    }
                }
            }
        }
        return checked;
    }

    public static void main(String[] args) throws ReflectiveOperationException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        final Field fiddle = CachedChunkBiomeResolver.class.getDeclaredField("fiddle");
        fiddle.setAccessible(true);
        final int checked = check(fiddle, 519434039539339L, -23, -64, 41, 384)
                + check(fiddle, -17835217671L, 15, 0, -20, 256);
        System.out.printf("Vanilla 26.4 getBiome parity: %,d block winners%n", checked);
    }
}
