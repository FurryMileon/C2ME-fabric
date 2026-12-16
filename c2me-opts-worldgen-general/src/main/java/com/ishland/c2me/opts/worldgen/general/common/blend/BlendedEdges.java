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

package com.ishland.c2me.opts.worldgen.general.common.blend;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import net.minecraft.util.math.noise.BlendedNoiseSampler;
import net.minecraft.util.math.noise.CompositeNoiseSampler;
import net.minecraft.util.math.noise.LatticedNoiseSampler;
import net.minecraft.util.math.noise.LegacyPerlinNoiseSampler;
import net.minecraft.util.math.noise.PerlinNoiseSampler;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.densityfunction.BinaryOperationDensityFunction;
import net.minecraft.world.gen.densityfunction.ClampDensityFunction;
import net.minecraft.world.gen.densityfunction.LerpDensityFunction;
import net.minecraft.world.gen.densityfunction.NoiseDensityFunction;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;

/** A capability attached only by the factory that constructed all three immutable FBM stacks. */
public interface BlendedEdges {
    void c2me$useBlendEdges();

    static boolean stock() {
        try {
            return WorldgenMixins.unmodified(BlendedNoiseSampler.class, LerpDensityFunction.SamplerVV.class, ClampDensityFunction.Sampler.class,
                    BinaryOperationDensityFunction.OffsetSampler.class, NoiseDensityFunction.UnshiftedSampler.class, CompositeNoiseSampler.class,
                    LegacyPerlinNoiseSampler.class, PerlinNoiseSampler.class, LatticedNoiseSampler.class, SamplingRegion.class,
                    SampleBuffer.class, PooledSampleBuffer.class) && WorldgenMixins.unmodified(CompositeNoiseSampler.class.getDeclaredClasses());
        } catch (TypeNotPresentException | LinkageError unavailable) {
            return false;
        }
    }
}
