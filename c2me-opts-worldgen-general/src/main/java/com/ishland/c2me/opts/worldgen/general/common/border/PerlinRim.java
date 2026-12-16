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

package com.ishland.c2me.opts.worldgen.general.common.border;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.common.cave.PerlinLayers;
import net.minecraft.SharedConstants;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.noise.CompositeNoiseSampler;
import net.minecraft.util.math.noise.LatticedNoiseSampler;
import net.minecraft.util.math.noise.NoiseSampler;
import net.minecraft.util.math.noise.PerlinNoiseSampler;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.densityfunction.NoiseDensityFunction;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;

/** Finished octave sums for the shared lattice faces of one compiled, seeded sampler. */
public final class PerlinRim {
    private static final Class<?> PLAIN_PERLIN = plainPerlin();

    private final NoiseSampler source;
    private final double xzScale, yScale;
    private final VolumeRim rim = new VolumeRim();

    private PerlinRim(NoiseSampler source, double xzScale, double yScale) {
        this.source = source;
        this.xzScale = xzScale;
        this.yScale = yScale;
    }

    public static PerlinRim create(NoiseSampler source, double xzScale, double yScale) {
        // Bound each effective scale to the regular lattice path's range. The existing
        // layer view checks exact octave types and limits frequency and amplitude.
        if (source == null || source.getClass() != PLAIN_PERLIN
                || !(Math.abs(xzScale) <= 0x1p16 && Math.abs(yScale) <= 0x1p16)
                || !(source instanceof PerlinLayers.Stack stack)) return null;
        PerlinLayers layers = stack.c2me$plainLayers();
        return layers == null || layers.size() == 0 ? null : new PerlinRim(source, xzScale, yScale);
    }

    public static boolean stock(NoiseSampler noise) {
        return noise.getClass() == PLAIN_PERLIN;
    }

    private static Class<?> plainPerlin() {
        if (SharedConstants.DEBUG_ENABLE_FARLANDS) return null;
        try {
            Class<?> perlin = CompositeNoiseSampler.MultiPerlin.class;
            Class<?> layer = CompositeNoiseSampler.Component.class;
            Class<?> gradient = LatticedNoiseSampler.LatticePointDirection.class;
            return WorldgenMixins.unmodified(NoiseDensityFunction.UnshiftedSampler.class, CompositeNoiseSampler.class, CompositeNoiseSampler.Builder.class,
                    perlin, layer, PerlinNoiseSampler.class, LatticedNoiseSampler.class, gradient, MathHelper.class,
                    SamplingRegion.class, SampleBuffer.class, PooledSampleBuffer.class) ? perlin : null;
        } catch (LinkageError unavailable) {
            return null;
        }
    }

    /**
     * Called after the sampler's +0 fill. Returns -1 if the original call must run, 0 for a full
     * sample, or bits 1/2/4/8 for reused min-X/max-X/min-Z/max-Z faces, respectively.
     */
    public int sampleCleared(NoiseSampler noise, SampleBuffer output, SamplingRegion volume,
                             double xzScale, double yScale, float amplitude) {
        if (noise != source || amplitude != 1.0f
                || Double.doubleToRawLongBits(xzScale) != Double.doubleToRawLongBits(this.xzScale)
                || Double.doubleToRawLongBits(yScale) != Double.doubleToRawLongBits(this.yScale)) return -1;
        return rim.sample(this, output, volume, PerlinRim::sample);
    }

    private void sample(SampleBuffer output, SamplingRegion volume, boolean clipped) {
        if (clipped) output.fill(0.0f);
        // Use the ordinary per-octave dispatch, including Panama when installed. Only
        // X/Z endpoints are dropped; integer positions, the 49-row Y loop and all
        // float accumulation stay identical. The unshifted stack cannot be an operand
        // of the Java lattice's sparse blend path, which requires SmearedPerlin.
        source.fill(output, volume, xzScale, yScale, 1.0f);
    }
}
