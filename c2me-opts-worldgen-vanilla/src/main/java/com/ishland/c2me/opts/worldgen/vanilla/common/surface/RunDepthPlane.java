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

package com.ishland.c2me.opts.worldgen.vanilla.common.surface;

import com.ishland.c2me.base.common.theinterface.INativeSampleBuffer;
import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.base.mixin.access.IXoroshiro128PlusPlusRandomDeriver;
import com.ishland.c2me.opts.worldgen.general.common.cave.PerlinLayers;
import com.ishland.c2me.opts.worldgen.general.common.random_instances.RandomUtils;
import net.minecraft.util.math.noise.NoiseSampler;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.util.math.random.GaussianGenerator;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.math.random.RandomSplitter;
import net.minecraft.util.math.random.Xoroshiro128PlusPlusRandom;
import net.minecraft.util.math.random.Xoroshiro128PlusPlusRandomImpl;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.surfacebuilder.SurfaceBuilder;

/** One worker's last 16×16 run-depth noise field. The owning builder fixes the seeded sampler. */
public final class RunDepthPlane {
    static final boolean PLAIN_RANDOM = WorldgenMixins.unmodified(Xoroshiro128PlusPlusRandom.Splitter.class,
            Xoroshiro128PlusPlusRandom.class, Xoroshiro128PlusPlusRandomImpl.class, GaussianGenerator.class);
    private final SampleBuffer buffer = SampleBuffer.withCount(256);
    private Random random;
    private int minX, minZ;
    private boolean ready;

    private RunDepthPlane() {}

    public static ThreadLocal<RunDepthPlane> create(NoiseSampler noise) {
        if (!INativeSampleBuffer.class.isAssignableFrom(SampleBuffer.class)
                || !PerlinLayers.stock(noise) || !(noise instanceof PerlinLayers.Stack stack)
                || stack.c2me$plainLayers() == null || !SurfaceRuleProgram.unmodified(SurfaceBuilder.class)) return null;
        return ThreadLocal.withInitial(RunDepthPlane::new);
    }

    // sampleRunDepth immediately takes one nextDouble(). The generator never
    // escapes that call and needs no Gaussian state. Leave the exceptional
    // (0, 0) seed remapping in the original constructor.
    public Random split(RandomSplitter splitter, int x, int y, int z) {
        if (!PLAIN_RANDOM || splitter.getClass() != Xoroshiro128PlusPlusRandom.Splitter.class
                || ((IXoroshiro128PlusPlusRandomDeriver) splitter).getSeedHi() == 0L) return null;
        if (random == null) random = RandomUtils.getRandom(splitter);
        RandomUtils.derive(splitter, random, x, y, z);
        return random;
    }

    public float sample(NoiseSampler noise, int x, int z) {
        if (!ready || minX != (x & ~15) || minZ != (z & ~15)) {
            // fillChunk starts at the corner. Do not expand arbitrary point queries.
            if (((x | z) & 15) != 0) return noise.sample(x, 0, z);
            ready = false;
            buffer.fill(0.0f);
            // Unit scales preserve the point sampler's coordinate products. Each
            // gradient adds just two non-zero terms, in the same octave sum order.
            noise.fill(buffer, new SamplingRegion(16, 1, 16, x, 0, z), 1.0, 1.0, 1.0f);
            minX = x;
            minZ = z;
            ready = true;
        }
        return buffer.get((x & 15) * 16 + (z & 15));
    }
}
