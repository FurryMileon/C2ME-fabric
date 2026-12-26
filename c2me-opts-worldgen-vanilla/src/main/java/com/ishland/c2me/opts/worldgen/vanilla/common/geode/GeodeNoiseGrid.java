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

package com.ishland.c2me.opts.worldgen.vanilla.common.geode;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.common.cave.PerlinLayers;
import net.minecraft.SharedConstants;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Interval;
import net.minecraft.util.math.noise.NoiseSampler;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.feature.GeodeFeature;
import net.minecraft.world.gen.sampler.SampleBuffer;

import java.util.Arrays;

public final class GeodeNoiseGrid implements NoiseSampler {
    private static final boolean PLAIN = WorldgenMixins.unmodified(GeodeFeature.class, "generate")
            & WorldgenMixins.unmodified(BlockPos.Mutable.class, "iterate", "set", "getX", "getY", "getZ");
    private static final int WIDTH = 33;
    private static final int SAMPLES = WIDTH * WIDTH * WIDTH;
    private static final ThreadLocal<Slot> POOL = ThreadLocal.withInitial(Slot::new);

    // The exact size lets the native volume kernel fill it; it matches the scalar samples bit for bit.
    private final SampleBuffer buffer = SampleBuffer.withCount(SAMPLES);
    private NoiseSampler source;
    private int minX, minY, minZ;

    private GeodeNoiseGrid() {}

    public static GeodeNoiseGrid prepare(NoiseSampler source, BlockPos min, BlockPos max) {
        if (!PLAIN || !(source instanceof PerlinLayers.Stack stack) || !PerlinLayers.stock(source)
                || SharedConstants.DEBUG_ENABLE_FARLANDS || Thread.currentThread().isVirtual()) return null;
        int x = min.getX(), y = min.getY(), z = min.getZ();
        if (max.getX() - (long) x != WIDTH - 1 || max.getY() - (long) y != WIDTH - 1
                || max.getZ() - (long) z != WIDTH - 1) return null;
        PerlinLayers layers = stack.c2me$plainLayers();
        if (layers == null || layers.size() != 2) return null;

        Slot slot = POOL.get();
        GeodeNoiseGrid grid = slot.free;
        slot.free = null;
        if (grid == null) grid = new GeodeNoiseGrid();
        grid.minX = x;
        grid.minY = y;
        grid.minZ = z;
        grid.source = source;
        Arrays.fill(grid.buffer.getElems(), 0, SAMPLES, 0.0f);
        // Plain Perlin gradients have only two nonzero components, so the volume dot's
        // different axis grouping is exact. The stack still accumulates layers in order.
        source.fill(grid.buffer, new SamplingRegion(WIDTH, WIDTH, WIDTH, x, y, z), 1.0, 1.0, 1.0f);
        return grid;
    }

    @Override
    public float sample(double x, double y, double z) {
        // GeodeFeature passes the integer coordinates from this same BlockPos.iterate box.
        int i = (int) x - minX, j = (int) y - minY, k = (int) z - minZ;
        if (Integer.compareUnsigned(i, WIDTH) >= 0 || Integer.compareUnsigned(j, WIDTH) >= 0
                || Integer.compareUnsigned(k, WIDTH) >= 0 || x != (int) x || y != (int) y || z != (int) z) {
            return source.sample(x, y, z);
        }
        return buffer.get((i * WIDTH + k) * WIDTH + j);
    }

    @Override
    public float sample(double x, double z) { return source.sample(x, z); }

    @Override
    public Interval getRange() { return source.getRange(); }

    public void release() {
        source = null;
        POOL.get().free = this;
    }

    private static final class Slot {
        private GeodeNoiseGrid free;
    }
}
