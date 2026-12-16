// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.waterline;

import net.minecraft.SharedConstants;
import net.minecraft.util.Interval;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.densityfunction.DensitySamplerSet;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

/** A lower bound on Y where non-positive density is enough to prove air in the height search. */
public interface ColumnAir {
    int c2me$columnAirFromY();

    boolean SUPPORTED = compatible(Aquifer.NoiseBasedAquifer.class) && compatible(NoiseChunk.class)
            && compatible(NoiseBasedChunkGenerator.class) && compatible(Aquifer.FluidStatus.class);

    private static boolean compatible(Class<?> type) {
        try {
            return knownMixins(type);
        } catch (LinkageError | TypeNotPresentException unavailable) {
            // A foreign method signature may refer to another optional mod.
            return false;
        }
    }

    private static boolean knownMixins(Class<?> type) {
        boolean enabled = type != Aquifer.NoiseBasedAquifer.class;
        for (var method : type.getDeclaredMethods()) {
            var origin = method.getDeclaredAnnotation(MixinMerged.class);
            if (origin == null) continue;
            switch (origin.mixin()) {
                // Require the upstream mixin to be active: this also respects its config and mod exclusions.
                case "com.ishland.c2me.opts.worldgen.vanilla.mixin.aquifer.MixinAquiferSamplerImpl" -> enabled = true;
                case "com.ishland.c2me.opts.worldgen.kernels.waterline.mixin.MixinAquifer",
                     "com.ishland.c2me.opts.worldgen.kernels.waterline.mixin.MixinNoiseChunk",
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

    static int limit(int surface, DensitySamplerSet samplers, Aquifer.Config config, PositionalRandomFactory random,
                     DensityVolume volume, Aquifer.FluidPicker picker) {
        if (!SUPPORTED || SharedConstants.DEBUG_DISABLE_FLUID_GENERATION || SharedConstants.DEBUG_DISABLE_AQUIFERS
                || !picker.getClass().isHidden() || picker.getClass().getNestHost() != NoiseBasedChunkGenerator.class
                || samplers.getClass().getNestHost() != RandomState.class
                || (random.getClass() != XoroshiroRandomSource.XoroshiroPositionalRandomFactory.class
                && random.getClass() != LegacyRandomSource.LegacyPositionalRandomFactory.class)
                || volume.stepBlockY() != 1 || volume.minBlockY() < -2000 || volume.maxBlockY() > 2000
                || volume.minBlockX() < -30_000_000 || volume.maxBlockX() > 30_000_000
                || volume.minBlockZ() < -30_000_000 || volume.maxBlockZ() > 30_000_000
                || !SurfaceGraph.supports(config)) return Integer.MAX_VALUE;

        // The generator's picker at y=0 selects sea level even if it is below the lava cutoff.
        int sea = picker.computeFluid(0, 0, 0).fluidLevel();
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
        return range.min() >= -0x1p20f && range.max() <= 0x1p20f;
    }
}
