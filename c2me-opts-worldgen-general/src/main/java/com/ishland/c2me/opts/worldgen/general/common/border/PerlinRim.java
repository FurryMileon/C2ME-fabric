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

import com.ishland.c2me.opts.worldgen.general.common.cave.PerlinLayers;
import net.minecraft.util.math.noise.NoiseSampler;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.sampler.SampleBuffer;

/** Finished octave sums for the shared lattice faces of one compiled, seeded sampler. */
public final class PerlinRim {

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
        if (!(Math.abs(xzScale) <= 0x1p16 && Math.abs(yScale) <= 0x1p16)) return null;
        if (PerlinLayers.stock(source) && source instanceof PerlinLayers.Stack stack) {
            PerlinLayers layers = stack.c2me$plainLayers();
            if (layers == null || layers.size() == 0) return null;
        } else if (!PerlinLayers.completeLegacy(source)) return null;
        return new PerlinRim(source, xzScale, yScale);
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
        // float accumulation stay identical. completeLegacy excludes sparse blend operands.
        source.fill(output, volume, xzScale, yScale, 1.0f);
    }
}
