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

package com.ishland.c2me.opts.worldgen.general.common.climate;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.base.mixin.access.IMultiNoiseBiomeSource;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.biome.source.BiomeCoords;
import net.minecraft.world.biome.source.BiomeSupplier;
import net.minecraft.world.biome.source.MultiNoiseBiomeSource;
import net.minecraft.world.biome.source.util.MultiNoiseUtil;
import net.minecraft.world.gen.densityfunction.SliceDensityFunction;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.Sampler;
import org.jetbrains.annotations.Nullable;

/** A bounded resolver needs a full quart volume only for axes that vary with Y. */
public final class ClimateColumns {
    private static final boolean PLAIN = ChunkClimate.PLAIN && WorldgenMixins.unmodified(
            MultiNoiseUtil.MultiNoiseSampler.class, Sampler.Contextual.class, SliceDensityFunction.SamplerY.class,
            SampleBuffer.class, PooledSampleBuffer.class, SamplingRegion.class, BiomeCoords.class);

    private ClimateColumns() {}

    public static @Nullable BiomeSupplier create(MultiNoiseBiomeSource source, MultiNoiseUtil.MultiNoiseSampler sampler,
                                                 int x, int y, int z, int width, int height, int length) {
        if (!PLAIN || source.getClass() != MultiNoiseBiomeSource.class || width != 4 || length != 4
                || height < 2 || height > 1024
                || !(sampler.temperature().sampler() instanceof SliceDensityFunction.SamplerY)
                || !(sampler.humidity().sampler() instanceof SliceDensityFunction.SamplerY)
                || !(sampler.continentalness().sampler() instanceof SliceDensityFunction.SamplerY)
                || !(sampler.erosion().sampler() instanceof SliceDensityFunction.SamplerY)
                || !(sampler.weirdness().sampler() instanceof SliceDensityFunction.SamplerY)) return null;

        var volume = new SamplingRegion(width, height, length, BiomeCoords.toBlock(x), BiomeCoords.toBlock(y),
                BiomeCoords.toBlock(z), 4, 4, 4);
        long[] axes = new long[16 * 5];
        var depth = SampleBuffer.withCount(volume.getVolume());
        // Keep the order in which the six samplers populate their shared context.
        plane(sampler.temperature(), volume, axes, 0);
        plane(sampler.humidity(), volume, axes, 1);
        plane(sampler.continentalness(), volume, axes, 2);
        plane(sampler.erosion(), volume, axes, 3);
        sampler.depth().fill(depth, volume);
        plane(sampler.weirdness(), volume, axes, 4);
        return (qx, qy, qz) -> {
            int index = volume.getIndex(qx - x, qy - y, qz - z);
            long d = MultiNoiseUtil.toLong(depth.get(index));
            // getIndex flattens before bounds checking. Even an out-of-column Y may name a valid
            // cell in the adjacent column, so recover the column from the same flattened index.
            int i = (index / height) * 5;
            return ChunkClimate.find(((IMultiNoiseBiomeSource) (Object) source).invokeGetBiomeEntries(),
                    axes[i], axes[i + 1], axes[i + 2], axes[i + 3], d, axes[i + 4], (qx & 3) << 2 | (qz & 3));
        };
    }

    // SamplerY already evaluates its input into this exact plane, then broadcasts
    // each sample over the full height. Keep the sixteen values instead. The
    // scratch lease ends here; returned resolvers never alias pooled storage.
    private static void plane(Sampler.Contextual bound, SamplingRegion volume, long[] axes, int offset) {
        var slice = (SliceDensityFunction.SamplerY) bound.sampler();
        var plane = new SamplingRegion(4, 1, 4, volume.minBlockX(), slice.y(), volume.minBlockZ(), 4, 4, 4);
        try (var samples = bound.context().allocateBufferFor(plane)) {
            slice.input().fill(bound.context(), samples, plane);
            for (int i = 0; i < 16; i++) axes[i * 5 + offset] = MultiNoiseUtil.toLong(samples.get(i));
        }
    }
}
