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

package com.ishland.c2me.opts.worldgen.vanilla.common.aquifer.column;

import net.minecraft.SharedConstants;
import net.minecraft.util.math.Interval;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.util.math.random.CheckedRandom;
import net.minecraft.util.math.random.RandomSplitter;
import net.minecraft.util.math.random.Xoroshiro128PlusPlusRandom;
import net.minecraft.world.gen.chunk.AquiferSampler;
import net.minecraft.world.gen.chunk.ChunkNoiseSampler;
import net.minecraft.world.gen.chunk.NoiseChunkGenerator;
import net.minecraft.world.gen.noise.NoiseConfig;
import net.minecraft.world.gen.sampler.ContextualSamplerProvider;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

/** A lower bound on Y where non-positive density is enough to prove air in the height search. */
public interface ColumnAir {
    int c2me$columnAirFromY();

    boolean SUPPORTED = compatible(AquiferSampler.Impl.class) && compatible(ChunkNoiseSampler.class)
            && compatible(NoiseChunkGenerator.class) && compatible(AquiferSampler.FluidLevel.class);

    private static boolean compatible(Class<?> type) {
        try {
            return knownMixins(type);
        } catch (LinkageError | TypeNotPresentException unavailable) {
            // A foreign method signature may refer to another optional mod.
            return false;
        }
    }

    private static boolean knownMixins(Class<?> type) {
        boolean enabled = type != AquiferSampler.Impl.class;
        for (var method : type.getDeclaredMethods()) {
            var origin = method.getDeclaredAnnotation(MixinMerged.class);
            if (origin == null) continue;
            switch (origin.mixin()) {
                // Require the upstream mixin to be active: this also respects its config and mod exclusions.
                case "com.ishland.c2me.opts.worldgen.vanilla.mixin.aquifer.MixinAquiferSamplerImpl" -> enabled = true;
                case "com.ishland.c2me.opts.worldgen.vanilla.mixin.aquifer.column.MixinAquifer",
                     "com.ishland.c2me.opts.worldgen.vanilla.mixin.aquifer.column.MixinNoiseChunk",
                     "com.ishland.c2me.opts.natives_math.mixin.MixinAquiferSamplerImpl",
                     "com.ishland.c2me.opts.worldgen.general.mixin.random_instances.MixinRedirectAtomicSimpleRandom",
                     "com.ishland.c2me.base.mixin.access.IAquiferSamplerImpl",
                     "com.ishland.c2me.base.mixin.access.IChunkNoiseSampler",
                     "com.ishland.c2me.base.mixin.access.INoiseChunkGenerator",
                     "com.ishland.c2me.opts.allocs.mixin.object_pooling_caching.MixinChunkNoiseSampler",
                     "com.ishland.c2me.opts.allocs.mixin.object_pooling_caching.MixinNoiseChunkGenerator",
                     "com.ishland.c2me.rewrites.chunksystem.mixin.MixinNoiseChunkGenerator",
                     // Fabric attaches the biome sampler seed; Lithium caches getSeaLevel, not the picker.
                     "net.fabricmc.fabric.mixin.biome.NoiseBasedChunkGeneratorMixin",
                     "net.caffeinemc.mods.lithium.mixin.gen.cached_generator_settings.NoiseBasedChunkGeneratorMixin" -> { }
                default -> { return false; }
            }
        }
        return enabled;
    }

    static int limit(int surface, ContextualSamplerProvider samplers, AquiferSampler.Config config, RandomSplitter random,
                     SamplingRegion volume, AquiferSampler.FluidLevelSampler picker) {
        if (!SUPPORTED || SharedConstants.DEBUG_DISABLE_FLUID_GENERATION || SharedConstants.DEBUG_DISABLE_AQUIFERS
                || !picker.getClass().isHidden() || picker.getClass().getNestHost() != NoiseChunkGenerator.class
                || samplers.getClass().getNestHost() != NoiseConfig.class
                || (random.getClass() != Xoroshiro128PlusPlusRandom.Splitter.class
                && random.getClass() != CheckedRandom.Splitter.class)
                || volume.stepBlockY() != 1 || volume.minBlockY() < -2000 || volume.maxBlockY() > 2000
                || volume.minBlockX() < -30_000_000 || volume.maxBlockX() > 30_000_000
                || volume.minBlockZ() < -30_000_000 || volume.maxBlockZ() > 30_000_000
                || !SurfaceGraph.supports(config)) return Integer.MAX_VALUE;

        // The generator's picker at y=0 selects sea level even if it is below the lava cutoff.
        int sea = picker.getFluidLevel(0, 0, 0).y();
        // Pressure uses int sums and differences. Do not apply real-number bounds after overflow.
        if (sea < -2048 || sea > 2047 || surface < -2048 || surface > 2047
                || !bounded(config.surfaceLevel().range()) || !bounded(config.fluidLevelSpreadNoise().range())) {
            return Integer.MAX_VALUE;
        }
        // A randomized level cannot exceed the minimum sampled raw surface. Other levels
        // are the picker's sea/lava levels or BELOW_MIN_HEIGHT.
        // For unequal levels a,b and y >= max(a,b)+5, q=(max(a,b)-y-0.5)/2.5 <= -2.2:
        // no barrier sample, negative pressure. Equal levels give zero. Both statuses return AIR.
        return Math.max(Math.max(sea, -54), surface) + 5;
    }

    private static boolean bounded(Interval range) {
        return range.getMin() >= -0x1p20f && range.getMax() <= 0x1p20f;
    }
}
