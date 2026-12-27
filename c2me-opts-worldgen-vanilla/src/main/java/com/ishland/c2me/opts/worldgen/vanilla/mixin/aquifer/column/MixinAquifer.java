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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.aquifer.column;

import com.ishland.c2me.opts.worldgen.vanilla.common.aquifer.column.ColumnAir;
import com.ishland.c2me.opts.worldgen.vanilla.common.aquifer.surface.SurfacePages;
import com.ishland.c2me.opts.worldgen.vanilla.common.column.ColumnReuse;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.util.math.random.RandomSplitter;
import net.minecraft.world.gen.chunk.AquiferSampler;
import net.minecraft.world.gen.densityfunction.DensityFunction;
import net.minecraft.world.gen.densityfunction.DensityFunctionTypes;
import net.minecraft.world.gen.densityfunction.DensityFunctionVisitor;
import net.minecraft.world.gen.densityfunction.NoiseDensityFunction;
import net.minecraft.world.gen.sampler.ContextualSamplerProvider;
import net.minecraft.world.gen.sampler.Sampler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = AquiferSampler.Impl.class, priority = 1000)
public abstract class MixinAquifer implements ColumnAir, ColumnAir.Positional {
    @Shadow @Final private Long2IntMap surfaceLevelCache;
    @Shadow @Final private Sampler.Contextual surfaceLevel;
    @Shadow @Final private AquiferSampler.FluidLevelSampler fluidLevelSampler;
    @Shadow @Final private static int[][] CHUNK_POS_OFFSETS;
    @Unique private static final boolean c2me$hasNeighbors = c2me$containsNeighborhood();
    @Unique private int c2me$airFromY = Integer.MAX_VALUE;
    @Unique private AquiferSampler.Config c2me$levelConfig;
    @Unique private SurfacePages.Window c2me$surfaceWindow;

    @WrapMethod(method = "getMaxSurfaceLevel", require = 0, expect = 0)
    private int c2me$surfacePeak(int minX, int minZ, int maxX, int maxZ, Operation<Integer> original) {
        if (!ColumnAir.DIRECT_PAGES || !(surfaceLevel.sampler() instanceof SurfacePages pages)) {
            return original.call(minX, minZ, maxX, maxZ);
        }
        c2me$surfaceWindow = new SurfacePages.Window(pages);
        return c2me$surfaceWindow.maximum(minX, minZ, maxX, maxZ);
    }

    @WrapMethod(method = "getSurfaceLevel", require = 0, expect = 0)
    private int c2me$surfacePoint(int x, int z, Operation<Integer> original) {
        if (c2me$surfaceWindow == null) return original.call(x, z);
        return c2me$surfaceWindow.level(x, z);
    }

    @WrapMethod(method = "generateFluidLevel", require = 0, expect = 0)
    private AquiferSampler.FluidLevel c2me$centre(int x, int y, int z, Operation<AquiferSampler.FluidLevel> original) {
        if (c2me$levelConfig == null) return original.call(x, y, z);
        return c2me$surfaceWindow.centre(x, y, z, c2me$levelConfig, fluidLevelSampler, original);
    }

    @Unique private static boolean c2me$containsNeighborhood() {
        int bits = 0;
        for (int[] offset : CHUNK_POS_OFFSETS) {
            int x = offset[0] + 1, z = offset[1] + 1;
            if (x >= 0 && x < 3 && z >= 0 && z < 3) bits |= 1 << (3 * x + z);
        }
        return bits == 0x1ff;
    }

    @ModifyExpressionValue(method = "<init>", require = 0, expect = 0, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/gen/chunk/AquiferSampler$Impl;getMaxSurfaceLevel(IIII)I"))
    private int c2me$rememberSurface(int peak, ContextualSamplerProvider samplers, AquiferSampler.Config config,
                                     RandomSplitter random, SamplingRegion volume, AquiferSampler.FluidLevelSampler picker) {
        if (!ColumnAir.SUPPORTED) return peak;
        int surface = peak;
        int x0 = volume.minBlockX(), z0 = volume.minBlockZ();
        if (c2me$hasNeighbors && ((x0 | z0) & 15) == 0 && volume.sizeX() == 16 && volume.sizeZ() == 16
                && volume.stepBlockX() == 1 && volume.stepBlockZ() == 1) {
            // Centers are in chunks [-1,1]^2, jittered by 0..9. For every center
            // computeFluid samples an offset back into this chunk, so its minimum
            // cannot exceed the maximum over these nine cached quart positions.
            surface = Integer.MIN_VALUE;
            for (int x = 0; x <= 8; x += 4) {
                for (int z = 0; z <= 8; z += 4) {
                    int h = c2me$surfaceWindow == null
                            ? surfaceLevelCache.getOrDefault(ChunkPos.toLong(x0 + x, z0 + z), peak)
                            : c2me$surfaceWindow.level(x0 + x, z0 + z);
                    surface = Math.max(surface, h);
                }
            }
        }
        c2me$airFromY = ColumnAir.limit(surface, samplers, config, random, volume, picker);
        // A grouped query can populate the level cache ahead of the individual
        // probes. SurfacePages certifies the surface and exclusion. For the
        // other three centre samplers require uncached point noise.
        if (ColumnReuse.GROUP_LEVELS && c2me$airFromY != Integer.MAX_VALUE && c2me$surfaceWindow != null
                && picker.getFluidLevel(0, 0, 0).state() == Blocks.WATER.getDefaultState()
                && c2me$plainNoise(config.fluidLevelFloodednessNoise())
                && c2me$plainNoise(config.fluidLevelSpreadNoise())
                && c2me$plainNoise(config.lavaNoise())) {
            c2me$levelConfig = config;
        }
        return peak;
    }

    @Unique private static boolean c2me$plainNoise(DensityFunction function) {
        return DensityFunctionVisitor.INLINING.visit(function) instanceof NoiseDensityFunction noise
                && noise.shiftX().equals(DensityFunctionTypes.zero())
                && noise.shiftY().equals(DensityFunctionTypes.zero())
                && noise.shiftZ().equals(DensityFunctionTypes.zero());
    }

    @Override public boolean c2me$canGroupLevels() { return c2me$levelConfig != null; }

    @Override public int c2me$columnAirFromY() { return c2me$airFromY; }

    @Override public boolean c2me$positionOnly() { return surfaceLevel.sampler() instanceof SurfacePages; }
}
