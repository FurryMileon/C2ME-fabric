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

package com.ishland.c2me.opts.worldgen.general.mixin.fiddle;

import com.ishland.c2me.opts.worldgen.general.common.fiddle.CachedBiomeFiddle;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.BiomeSupplier;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.gen.GenerationBiomeView;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GenerationBiomeView.class, priority = 1000)
public abstract class MixinCachedChunkBiomeResolver {

    @Shadow @Final private RegistryEntry<Biome>[] biomes;
    @Shadow @Final private double[] jitters;
    @Shadow @Final private int biomeHeight;
    @Shadow @Final private int baseBiomeX;
    @Shadow @Final private int baseBiomeY;
    @Shadow @Final private int baseBiomeZ;

    @Unique private volatile long c2me$fiddleGeneration;

    @Inject(method = "generate", at = @At("HEAD"), require = 1)
    private void c2me$noteFiddleRefill(BiomeSupplier source, long seed, CallbackInfo ci) {
        ++this.c2me$fiddleGeneration;
    }

    @Inject(method = "fillBiomeCellSlow", at = @At("HEAD"), cancellable = true, require = 1)
    private void c2me$fillFiddledColumns(PalettedContainer<RegistryEntry<Biome>> palette,
                                       int blockX, int blockY, int blockZ,
                                       int xStart, int yStart, int zStart, int xEnd, int zEnd, int yEnd,
                                       CallbackInfo ci) {
        final GenerationBiomeView resolver = (GenerationBiomeView) (Object) this;
        // Preserve virtual getBiome dispatch on extension resolvers.
        if (resolver.getClass() != GenerationBiomeView.class) {
            return;
        }

        final int height = yEnd - yStart + 1;
        if (height != 2 && height != 4) {
            return;
        }
        final int x = blockX + xStart - 2;
        final int y = blockY + yStart - 2;
        final int z = blockZ + zStart - 2;
        if ((x >> 2) != ((blockX + xEnd - 2) >> 2)
                || (y >> 2) != ((blockY + yEnd - 2) >> 2)
                || (z >> 2) != ((blockZ + zEnd - 2) >> 2)) {
            return;
        }

        final int quartX = (x >> 2) - this.baseBiomeX;
        final int quartY = (y >> 2) - this.baseBiomeY;
        final int quartZ = (z >> 2) - this.baseBiomeZ;
        final int ySize = this.biomeHeight;
        if (quartX < 0 || quartX >= 5 || quartY < 0 || quartY >= ySize - 1 || quartZ < 0 || quartZ >= 5) {
            return;
        }
        final int base = (quartX * 6 + quartZ) * ySize + quartY;
        final int xStride = ySize * 6;
        final double dy = (y & 3) * 0.25;
        for (int localX = xStart; localX <= xEnd; ++localX) {
            final double dx = ((blockX + localX - 2) & 3) * 0.25;
            for (int localZ = zStart; localZ <= zEnd; ++localZ) {
                final double dz = ((blockZ + localZ - 2) & 3) * 0.25;
                final long generation = this.c2me$fiddleGeneration;
                int corners = CachedBiomeFiddle.nearestColumn(this.jitters, base, ySize, dx, dy, dz, height == 4);
                for (int localY = yStart; localY <= yEnd; ++localY) {
                    final RegistryEntry<Biome> biome;
                    // A palette callback can reenter fill; never reuse computed winners after that.
                    if (generation == this.c2me$fiddleGeneration) {
                        final int corner = corners & 7;
                        biome = this.biomes[base + (corner >> 2) * xStride
                                + ((corner >> 1) & 1) + (corner & 1) * ySize];
                    } else {
                        biome = resolver.getBiome(blockX + localX, blockY + localY, blockZ + localZ);
                    }
                    palette.setUnsafe(localX, localY, localZ, biome);
                    corners >>>= 3;
                }
            }
        }
        ci.cancel();
    }
}
