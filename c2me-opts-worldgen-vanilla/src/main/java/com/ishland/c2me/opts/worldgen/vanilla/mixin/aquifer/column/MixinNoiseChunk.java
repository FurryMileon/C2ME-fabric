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

import com.ishland.c2me.base.common.theinterface.INativeAquiferColumn;
import com.ishland.c2me.opts.worldgen.vanilla.common.aquifer.column.ColumnAir;
import com.ishland.c2me.opts.worldgen.vanilla.common.aquifer.column.SurfaceGraph;
import com.ishland.c2me.opts.worldgen.vanilla.common.aquifer.surface.SurfacePages;
import com.ishland.c2me.opts.worldgen.vanilla.common.column.ColumnReuse;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.util.context.ContextParameterMap;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.util.math.random.RandomSplitter;
import net.minecraft.world.gen.chunk.AquiferSampler;
import net.minecraft.world.gen.chunk.Blender;
import net.minecraft.world.gen.chunk.ChunkNoiseSampler;
import net.minecraft.world.gen.chunk.VerticalBlockSample;
import net.minecraft.world.gen.densityfunction.DensityFunction;
import net.minecraft.world.gen.noise.NoiseConfig;
import net.minecraft.world.gen.sampler.ContextualSamplerProvider;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = ChunkNoiseSampler.class, priority = 1000)
public abstract class MixinNoiseChunk {
    @WrapOperation(method = "<init>", require = 0, expect = 0, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/gen/chunk/ChunkNoiseSampler;findMaxY(Lnet/minecraft/util/math/noise/SamplingRegion;IILnet/minecraft/world/gen/sampler/PooledSampleBuffer;Lnet/minecraft/world/gen/chunk/AquiferSampler;)I"))
    private static int c2me$columnTop(SamplingRegion v, int x, int z, PooledSampleBuffer density,
                                      AquiferSampler aquifer, Operation<Integer> original) {
        if (aquifer.getClass() != AquiferSampler.Impl.class || !(aquifer instanceof ColumnAir bound)
                || bound.c2me$columnAirFromY() == Integer.MAX_VALUE) {
            return original.call(v, x, z, density, aquifer);
        }
        int y = v.sizeY() - 1;
        int index = v.getIndex(x, y, z);
        int lower = Math.max(1, bound.c2me$columnAirFromY() - v.minBlockY());
        // Never skip the last probe, even in an empty column: it sets shouldScheduleFluidUpdate.
        // prepareColumn needs the flag at every Y, so it deliberately doesn't use this shortcut.
        if (y - lower >= 31 && ColumnReuse.DIRECT && density.getClass() == PooledSampleBuffer.class
                && aquifer instanceof INativeAquiferColumn kernel) {
            int skip = kernel.c2me$airSuffix(density.getElems(), index - (y - lower), y - lower + 1);
            index -= skip;
            y -= skip;
        }
        while (y >= lower && density.get(index) <= 0.0F) {
            --index;
            --y;
        }
        int bx = v.translateX(x), bz = v.translateZ(z);
        for (; y >= 0; --y, --index) {
            if (aquifer.apply(bx, v.translateY(y), bz, density.get(index)) != VerticalBlockSample.AIR) return y;
        }
        return -1;
    }

    // Blending makes the surface level depend on the chunk's own blend data.
    @WrapOperation(method = "<init>", require = 0, expect = 0, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/gen/chunk/AquiferSampler$Config;createSampler(Lnet/minecraft/world/gen/sampler/ContextualSamplerProvider;Lnet/minecraft/util/math/random/RandomSplitter;Lnet/minecraft/util/math/noise/SamplingRegion;Lnet/minecraft/world/gen/chunk/AquiferSampler$FluidLevelSampler;)Lnet/minecraft/world/gen/chunk/AquiferSampler;"))
    private AquiferSampler c2me$pageSurface(AquiferSampler.Config aquifers, ContextualSamplerProvider samplers,
                                            RandomSplitter random, SamplingRegion volume,
                                            AquiferSampler.FluidLevelSampler picker, Operation<AquiferSampler> original,
                                            NoiseConfig noiseConfig, SamplingRegion region, ContextParameterMap params,
                                            DensityFunction density, AquiferSampler.Config config,
                                            AquiferSampler.FluidLevelSampler fluidPicker) {
        if (ColumnAir.SUPPORTED && SurfaceGraph.shares(aquifers) && samplers.getClass().getNestHost() == NoiseConfig.class
                && params.getNullable(Blender.BLENDER) == null && params.getNullable(Blender.BLENDER_ALPHA) == null
                && params.getNullable(Blender.BLENDER_OFFSET) == null
                && (Object) noiseConfig instanceof SurfacePages.Owner owner) {
            DensityFunction surfaceLevel = aquifers.surfaceLevel();
            samplers = new SurfacePages.Samplers(samplers, surfaceLevel, owner.c2me$surfacePages(surfaceLevel));
        }
        return original.call(aquifers, samplers, random, volume, picker);
    }
}
