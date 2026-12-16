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

package com.ishland.c2me.opts.worldgen.general.common.quart;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.biome.source.MultiNoiseBiomeSource;
import net.minecraft.world.biome.source.util.MultiNoiseUtil;
import net.minecraft.world.gen.densityfunction.ConstantDensityFunction;
import net.minecraft.world.gen.densityfunction.SliceDensityFunction;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.Sampler;

/** A chunk resolver's destination for an input that writes whole Y columns. */
public final class QuartPlaneBuffer extends SampleBuffer {
    public static final boolean PLAIN = WorldgenMixins.unmodified(MultiNoiseBiomeSource.class, MultiNoiseUtil.MultiNoiseSampler.class, SamplingRegion.class,
            Sampler.Contextual.class, SliceDensityFunction.SamplerY.class, ConstantDensityFunction.Sampler.class, SampleBuffer.class);
    private final long columnReciprocal;

    private QuartPlaneBuffer(int columns, int height) {
        super(columns);
        this.columnReciprocal = Long.divideUnsigned(-1L, height) + 1;
    }

    public static SampleBuffer tryCreate(Sampler sampler, SamplingRegion volume) {
        int height = volume.sizeY();
        // With height > 1, YSampler always broadcasts via setRange; its child still receives
        // the original scoped plane buffer and cache key. A direct constant only calls fill.
        if (height > 1 && (sampler instanceof SliceDensityFunction.SamplerY || sampler instanceof ConstantDensityFunction.Sampler)) {
            return new QuartPlaneBuffer(volume.sizeX() * volume.sizeZ(), height);
        }
        return null;
    }

    @Override
    public void fill(int start, int length, float value) {
        this.elems[this.columnAt(start)] = value;
    }

    @Override
    public float get(int index) {
        return this.elems[this.columnAt(index)];
    }

    private int columnAt(int index) {
        // ceil(2^64 / height) yields exact division for an unsigned int: the quotient's
        // error is < 2^-32, less than the 1/height gap to the next integer.
        // An originally negative index maps beyond the plane, so it still throws.
        return (int) Math.unsignedMultiplyHigh(Integer.toUnsignedLong(index), this.columnReciprocal);
    }
}
