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

import com.ishland.c2me.base.common.theinterface.INativePerlinSampler;
import com.ishland.c2me.base.common.theinterface.INativeSampleBuffer;
import com.ishland.c2me.base.mixin.access.ICompositeNoiseSampler;
import com.ishland.c2me.base.mixin.access.ILatticedNoiseSampler;
import com.ishland.c2me.opts.worldgen.general.common.cave.PerlinLayers;
import com.ishland.c2me.opts.worldgen.general.mixin.border.LegacySmear;
import com.ishland.c2me.opts.worldgen.general.mixin.shift.NoiseOffsets;
import net.minecraft.util.math.noise.LegacyPerlinNoiseSampler;
import net.minecraft.util.math.noise.NoiseSampler;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;

/** Finished octave sums for the shared lattice faces of one compiled, seeded sampler. */
public final class PerlinRim {

    private final NoiseSampler source;
    private final double xzScale, yScale;
    private final VolumeRim rim = new VolumeRim();
    private final INativePerlinSampler.Stack stack;

    private PerlinRim(NoiseSampler source, double xzScale, double yScale) {
        this.source = source;
        this.xzScale = xzScale;
        this.yScale = yScale;
        this.stack = prepare((ICompositeNoiseSampler) source, xzScale, yScale);
    }

    // PerlinLayers has verified the exact component and octave types. Prepare the
    // regular Y rows once; the native table never retains a game or buffer pointer.
    private static INativePerlinSampler.Stack prepare(ICompositeNoiseSampler source, double xz, double y) {
        var layers = source.getComponents();
        if (!(layers[0].noise() instanceof INativePerlinSampler sampler)) return null;
        var stack = sampler.c2me$allocateStack(layers.length);
        if (stack == null) return null;
        for (int i = 0; i < layers.length; i++) {
            var layer = layers[i];
            var noise = layer.noise();
            var offsets = (NoiseOffsets) noise;
            double smear = 0;
            if (noise instanceof LegacyPerlinNoiseSampler) {
                smear = ((LegacySmear) noise).c2me$smear();
                if (!(smear >= 0x1p-30 && Double.isFinite(smear))) return null;
            }
            stack.prepare(i, ((ILatticedNoiseSampler) noise).getPermutation(), offsets.c2me$offsetX(),
                    offsets.c2me$offsetY(), offsets.c2me$offsetZ(), xz * layer.frequency(), y * layer.frequency(),
                    layer.amplitude(), smear);
        }
        return stack;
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
        // Single-column height queries have no shared faces, but use the same vertical grid.
        if (stack != null && volume.sizeX() <= 2 && volume.sizeZ() <= 2 && volume.sizeY() == 49
                && volume.minBlockY() == -64 && volume.stepBlockX() == 4 && volume.stepBlockZ() == 4
                && volume.stepBlockY() == 8 && output.count() == volume.getVolume()
                && (output.getClass() == SampleBuffer.class || output.getClass() == PooledSampleBuffer.class)) {
            sample(output, volume, false);
            return 0;
        }
        return rim.sample(this, output, volume, PerlinRim::sample);
    }

    private void sample(SampleBuffer output, SamplingRegion volume, boolean clipped) {
        if (clipped) output.fill(0.0f);
        if (stack != null && output instanceof INativeSampleBuffer buffer) {
            if (stack.sample(buffer.c2me$getHeapBackedMemorySegment(), volume.sizeX(), volume.sizeZ(),
                    volume.minBlockX(), volume.minBlockZ())) return;
            // A horizontal lattice endpoint can occur in any octave. Redo the whole
            // sum with the ordinary signed-zero handling, not just its remaining suffix.
            output.fill(0.0f);
        }
        source.fill(output, volume, xzScale, yScale, 1.0f);
    }
}
