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

package com.ishland.c2me.threading.lighting.mixin.vanilla_engine;

import com.ishland.c2me.threading.lighting.LightPaths;
import com.ishland.c2me.threading.lighting.own.OwnLight;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.world.chunk.ChunkNibbleArray;
import net.minecraft.world.chunk.light.ChunkLightProvider;
import net.minecraft.world.chunk.light.ChunkSkyLight;
import net.minecraft.world.chunk.light.ChunkSkyLightProvider;
import net.minecraft.world.chunk.light.SkyLightStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.Arrays;
import java.util.Objects;

@Mixin(ChunkSkyLightProvider.class)
public abstract class MixinChunkSkyLightProvider extends ChunkLightProvider<SkyLightStorage.Data, SkyLightStorage> {
    @Shadow @Final private ChunkSkyLight defaultSkyLight;

    @Shadow private ChunkSkyLight getSkyLight(int chunkX, int chunkZ) {
        throw new AssertionError();
    }

    private MixinChunkSkyLightProvider() {
        super(null, null);
    }

    // Reads each column's sources once instead of once per section, and fills open sky sections whole.
    @WrapMethod(method = "propagateLight")
    private void c2me$propagateLight(ChunkPos chunkPos, Operation<Void> original) {
        // Also for a mod's version of this: the sources are propagated either way.
        ((OwnLight.Engine) this.lightStorage).c2me$noteSources(ChunkSectionPos.withZeroY(chunkPos.x(), chunkPos.z()));
        if (!LightPaths.SKY_COLUMNS) {
            original.call(chunkPos);
            return;
        }
        final int chunkX = chunkPos.x();
        final int chunkZ = chunkPos.z();
        final long column = ChunkSectionPos.withZeroY(chunkX, chunkZ);
        this.lightStorage.setColumnEnabled(column, true);
        final ChunkSkyLight sources = Objects.requireNonNullElse(this.getSkyLight(chunkX, chunkZ), this.defaultSkyLight);
        final ChunkSkyLight north = Objects.requireNonNullElse(this.getSkyLight(chunkX, chunkZ - 1), this.defaultSkyLight);
        final ChunkSkyLight south = Objects.requireNonNullElse(this.getSkyLight(chunkX, chunkZ + 1), this.defaultSkyLight);
        final ChunkSkyLight west = Objects.requireNonNullElse(this.getSkyLight(chunkX - 1, chunkZ), this.defaultSkyLight);
        final ChunkSkyLight east = Objects.requireNonNullElse(this.getSkyLight(chunkX + 1, chunkZ), this.defaultSkyLight);

        final int[] lowest = new int[256];
        int highestLowest = Integer.MIN_VALUE;
        for (int i = 0; i < 256; i++) {
            lowest[i] = sources.get(i & 15, i >> 4);
            highestLowest = Math.max(highestLowest, lowest[i]);
        }
        // Lowest sources of the four adjacent columns, in NORTH, SOUTH, WEST, EAST order.
        final int[] adjacent = new int[256 * 4];
        int highestAdjacent = Integer.MIN_VALUE;
        for (int i = 0; i < 256; i++) {
            final int x = i & 15;
            final int z = i >> 4;
            adjacent[i * 4] = z == 0 ? north.get(x, 15) : lowest[i - 16];
            adjacent[i * 4 + 1] = z == 15 ? south.get(x, 0) : lowest[i + 16];
            adjacent[i * 4 + 2] = x == 0 ? west.get(15, z) : lowest[i - 1];
            adjacent[i * 4 + 3] = x == 15 ? east.get(0, z) : lowest[i + 1];
            for (int side = 0; side < 4; side++) highestAdjacent = Math.max(highestAdjacent, adjacent[i * 4 + side]);
        }

        final int sectionMinX = ChunkSectionPos.getBlockCoord(chunkX);
        final int sectionMinZ = ChunkSectionPos.getBlockCoord(chunkZ);
        final int bottomSectionY = this.lightStorage.getMinSectionY();
        for (int sectionY = this.lightStorage.getTopSectionForColumn(column) - 1; sectionY >= bottomSectionY; sectionY--) {
            final ChunkNibbleArray layer = this.lightStorage.getModifiableLightSection(
                    ChunkSectionPos.asLong(chunkX, sectionY, chunkZ));
            if (layer == null) continue;
            final int minY = ChunkSectionPos.getBlockCoord(sectionY);
            final int maxY = minY + 15;
            if (highestLowest < minY && highestAdjacent <= minY) {
                // Every block is a source and none has a darker neighbour to spread to.
                Arrays.fill(layer.asByteArray(), (byte) -1);
                continue;
            }

            boolean sourcesBelow = false;
            for (int i = 0; i < 256; i++) {
                final int lowestSourceY = lowest[i];
                if (lowestSourceY > maxY) continue;
                final int x = i & 15;
                final int z = i >> 4;
                final int northY = adjacent[i * 4];
                final int southY = adjacent[i * 4 + 1];
                final int westY = adjacent[i * 4 + 2];
                final int eastY = adjacent[i * 4 + 3];
                final int adjacentY = Math.max(Math.max(northY, southY), Math.max(westY, eastY));
                for (int y = maxY; y >= Math.max(minY, lowestSourceY); y--) {
                    layer.set(x, ChunkSectionPos.getLocalCoord(y), z, 15);
                    if (y == lowestSourceY || y < adjacentY) {
                        this.queueLightIncrease(BlockPos.asLong(sectionMinX + x, y, sectionMinZ + z),
                                ChunkLightProvider.PackedInfo.packSkyLightPropagation(
                                        y == lowestSourceY, y < northY, y < southY, y < westY, y < eastY));
                    }
                }
                if (lowestSourceY < minY) sourcesBelow = true;
            }
            if (!sourcesBelow) break;
        }
    }
}
