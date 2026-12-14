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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.biome;

import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.gen.GenerationBiomeView;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GenerationBiomeView.class)
public abstract class MixinGenerationBiomeView {
    @Shadow @Final private double[] jitters;
    @Shadow @Final private RegistryEntry<Biome>[] biomes;
    @Shadow @Final private int baseBiomeX;
    @Shadow @Final private int baseBiomeY;
    @Shadow @Final private int baseBiomeZ;
    @Shadow protected abstract int getBiomeCellIndex(int x, int y, int z);

    // Three axes, four possible offsets per axis, eight corners. No world references.
    @Unique private static final ThreadLocal<double[]> c2me$distances = ThreadLocal.withInitial(() -> new double[96]);

    @Inject(method = "fillBiomeCellSlow", at = @At("HEAD"), cancellable = true)
    private void resolveCell(PalettedContainer<RegistryEntry<Biome>> dest, int originX, int originY, int originZ,
                             int x0, int y0, int z0, int x1, int z1, int y1, CallbackInfo ci) {
        if (getClass() != (Class<?>) GenerationBiomeView.class) return;
        // Unlike the lower bounds, the last two upper bounds are Z, Y in this method.
        int ax = originX + x0 - 2, ay = originY + y0 - 2, az = originZ + z0 - 2;
        if ((ax & 3) + x1 - x0 >= 4 || (ay & 3) + y1 - y0 >= 4 || (az & 3) + z1 - z0 >= 4) return;
        int px = (ax >> 2) - baseBiomeX, py = (ay >> 2) - baseBiomeY, pz = (az >> 2) - baseBiomeZ;
        double[] d = c2me$distances.get();
        if (d == null) return; // nested palette write
        c2me$distances.set(null);
        try {
            for (int i = 0; i < 8; i++) {
                int dx = i >> 2, dy = (i >> 1) & 1, dz = i & 1;
                int j = 3 * getBiomeCellIndex(px + dx, py + dy, pz + dz);
                c2me$axis(d, i, ax, dx, x1 - x0, jitters[j]);
                c2me$axis(d, 32 + i, ay, dy, y1 - y0, jitters[j + 1]);
                c2me$axis(d, 64 + i, az, dz, z1 - z0, jitters[j + 2]);
            }
            for (int x = x0; x <= x1; x++) {
                int ix = (x - x0) * 8;
                for (int z = z0; z <= z1; z++) {
                    int iz = 64 + (z - z0) * 8;
                    for (int y = y0; y <= y1; y++) {
                        int iy = 32 + (y - y0) * 8;
                        double best = d[ix] + d[iy] + d[iz];
                        int corner = 0;
                        for (int i = 1; i < 8; i++) {
                            double candidate = d[ix + i] + d[iy + i] + d[iz + i];
                            if (candidate < best) {
                                best = candidate;
                                corner = i;
                            }
                        }
                        dest.setUnsafe(x, y, z, biomes[getBiomeCellIndex(px + (corner >> 2), py + ((corner >> 1) & 1), pz + (corner & 1))]);
                    }
                }
            }
        } finally {
            c2me$distances.set(d);
        }
        ci.cancel();
    }

    @Unique
    private static void c2me$axis(double[] d, int base, int start, int side, int last, double jitter) {
        for (int i = 0; i <= last; i++) {
            double delta = ((start & 3) + i) * 0.25 - side + jitter;
            d[base + i * 8] = delta * delta;
        }
    }
}
