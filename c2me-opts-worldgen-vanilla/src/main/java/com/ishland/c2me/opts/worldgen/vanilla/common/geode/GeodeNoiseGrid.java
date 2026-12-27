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
import com.mojang.datafixers.util.Pair;
import net.minecraft.SharedConstants;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Interval;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.noise.NoiseSampler;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.feature.GeodeFeature;
import net.minecraft.world.gen.sampler.SampleBuffer;

import java.util.Arrays;
import java.util.List;

public final class GeodeNoiseGrid implements NoiseSampler {
    private static final boolean PLAIN = WorldgenMixins.unmodified(GeodeFeature.class, "generate")
            & WorldgenMixins.unmodified(BlockPos.Mutable.class, "iterate", "set", "getX", "getY", "getZ");
    private static final boolean PLAIN_SHELL = WorldgenMixins.unmodified(BlockPos.class.getNestMembers())
            & WorldgenMixins.unmodified(BlockPos.Mutable.class, "getSquaredDistance")
            & WorldgenMixins.unmodified(MathHelper.class, "inverseSqrt")
            & WorldgenMixins.unmodified(org.joml.Math.class, Pair.class);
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

    /**
     * The only work before the outer-crust test is pure arithmetic. Bound every point by the
     * nearest possible distance and the largest noise in this grid. Leave the far corner alone:
     * vanilla visits X first, and its mutable cursor still ends at exactly the same position.
     */
    public BlockPos firstCandidate(BlockPos min, List<Pair<BlockPos, Integer>> points,
                                   double multiplier, double outerCrust) {
        if (!PLAIN_SHELL || !(multiplier >= 0.0) || points.isEmpty() || min.getClass() != BlockPos.class) return min;
        int x = WIDTH, y = WIDTH, z = WIDTH;
        for (var point : points) {
            BlockPos p = point.getFirst();
            if (p.getClass() != BlockPos.class || point.getSecond() < 0) return min;
            int dx = p.getX() - minX, dy = p.getY() - minY, dz = p.getZ() - minZ;
            if ((dx | dy | dz) < 0 || dx >= WIDTH || dy >= WIDTH || dz >= WIDTH) return min;
            x = Math.min(x, dx);
            y = Math.min(y, dy);
            z = Math.min(z, dz);
        }

        float peak = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < SAMPLES; i++) peak = Math.max(peak, buffer.get(i));
        double noise = peak * multiplier;
        int radius = 0;
        while (radius < Math.max(x, Math.max(y, z))) {
            // A discarded coordinate is at least radius+1 from every point along one axis.
            // Add in vanilla order, including the noise once per point, to preserve rounding.
            double term = MathHelper.inverseSqrt((double) ((radius + 1) * (radius + 1))) + noise;
            double sum = 0.0;
            for (int i = 0; i < points.size(); i++) sum += term;
            if (sum < outerCrust) {
                return new BlockPos(minX + Math.max(0, x - radius), minY + Math.max(0, y - radius),
                        minZ + Math.max(0, z - radius));
            }
            radius++;
        }
        return min;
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
