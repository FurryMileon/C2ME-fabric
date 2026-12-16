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

package com.ishland.c2me.opts.math.common.lattice;

import com.ishland.c2me.base.common.density.VolumeBuffers;
import com.ishland.c2me.base.common.theinterface.INativeSampleBuffer;
import net.minecraft.SharedConstants;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.noise.CompositeNoiseSampler;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.densityfunction.NoiseDensityFunction;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.SamplingContext;

public final class PerlinLattice {
    private static final ThreadLocal<PerlinLattice> SCRATCH = ThreadLocal.withInitial(PerlinLattice::new);

    // GradientNoise.GRADIENT in hash order, at a four-float stride.
    private static final float[] GRADIENTS = {
             1,  1,  0, 0,    -1,  1,  0, 0,
             1, -1,  0, 0,    -1, -1,  0, 0,
             1,  0,  1, 0,    -1,  0,  1, 0,
             1,  0, -1, 0,    -1,  0, -1, 0,
             0,  1,  1, 0,     0, -1,  1, 0,
             0,  1, -1, 0,     0, -1, -1, 0,
             1,  1,  0, 0,     0, -1,  1, 0,
            -1,  1,  0, 0,     0, -1, -1, 0
    };

    public final Axis x = new Axis(32);
    public final Axis y = new Axis(64);
    public final Axis z = new Axis(32);

    private final int[] xyPairs = new int[this.y.capacity()];
    private final int[] gradients = new int[this.y.capacity()];
    private final long[] live = new long[64];
    private SampleBuffer limit;
    private SamplingRegion limitGrid;

    private PerlinLattice() {
    }

    public static PerlinLattice scratch() {
        return SCRATCH.get();
    }

    private static int pair(short[] pairs, int index) {
        return pairs[index & 255] & 0xffff;
    }

    // Four gradient nibbles on one Y face: X0Z0, X1Z0, X0Z1, X1Z1.
    private static int face(short[] pairs, int x0y, int x1y, int z) {
        return (pairs[(x0y + z) & 255] & 0x0f0f) | ((pairs[(x1y + z) & 255] & 0x0f0f) << 4);
    }

    public static float sample(short[] pairs, int cellX, int cellY, int cellZ,
                               float x, float y, float z, float fadeYInput) {
        int px = pair(pairs, cellX);
        int x0y = pair(pairs, (px & 255) + cellY);
        int x1y = pair(pairs, (px >>> 8) + cellY);
        int lo = face(pairs, x0y & 255, x1y & 255, cellZ);
        int hi = face(pairs, x0y >>> 8, x1y >>> 8, cellZ);
        float x1 = x - 1.0f;
        float y1 = y - 1.0f;
        float z1 = z - 1.0f;
        return MathHelper.lerp3(MathHelper.perlinFade(x), MathHelper.perlinFade(fadeYInput), MathHelper.perlinFade(z),
                dot((lo << 2) & 60, x, y, z), dot((lo >>> 2) & 60, x1, y, z),
                dot((hi << 2) & 60, x, y1, z), dot((hi >>> 2) & 60, x1, y1, z),
                dot((lo >>> 6) & 60, x, y, z1), dot((lo >>> 10) & 60, x1, y, z1),
                dot((hi >>> 6) & 60, x, y1, z1), dot((hi >>> 10) & 60, x1, y1, z1));
    }

    public static boolean supported(SampleBuffer output, SamplingRegion volume, double scaleXz, double scaleY) {
        // Preserve overridden addTo(), and vanilla's sentinel for an unwrapped Y cell of Integer.MIN_VALUE.
        return !SharedConstants.DEBUG_ENABLE_FARLANDS && (output.getClass() == SampleBuffer.class
                || output.getClass() == PooledSampleBuffer.class) && output.count() >= volume.getVolume()
                && Math.abs(scaleXz) <= 0x1p32 && Math.abs(scaleY) <= 0x1p32;
    }

    private static float dot(int g, float x, float y, float z) {
        return GRADIENTS[g] * x + GRADIENTS[g + 1] * y + GRADIENTS[g + 2] * z;
    }

    private static float dotXz(int g, float x, float z) {
        return GRADIENTS[g] * x + GRADIENTS[g + 2] * z;
    }

    public static boolean canMask(SamplingContext ctx, SampleBuffer weights, SampleBuffer dst, SamplingRegion v,
                                  NoiseDensityFunction.UnshiftedSampler low, NoiseDensityFunction.UnshiftedSampler high) {
        // Dense native SIMD is faster than visiting a sparse Java mask for this grid.
        return !(dst instanceof INativeSampleBuffer)
                && v.sizeY() > 0 && v.sizeY() <= 64 && v.sizeX() > 0 && v.sizeX() <= 32 && v.sizeZ() > 0 && v.sizeZ() <= 32
                && v.sizeX() * v.sizeZ() <= 64 && dst.getClass() == PooledSampleBuffer.class && dst.count() == v.getVolume()
                && VolumeBuffers.supported(ctx, weights, v.getVolume()) && dst.getElems() != weights.getElems()
                && low.noise() instanceof CompositeNoiseSampler && low.noise().getClass() == high.noise().getClass()
                && low.noise().getClass().equals(CompositeNoiseSampler.MultiLegacyPerlin.class);
    }

    // Associate demand with exactly one borrowed output and only for the duration
    // of its synchronous stack call. Nested samples retain their normal path.
    public boolean beginLimit(SampleBuffer weights, SampleBuffer dst, SamplingRegion v, float excluded) {
        if (limit != null) return false;
        float[] a = weights.getElems();
        int height = v.sizeY();
        for (int col = 0, i = 0; i < v.getVolume(); ++col) {
            long mask = 0;
            for (int j = 0; j < height; ++j) {
                if (a[i++] != excluded) mask |= 1L << j;
            }
            live[col] = mask;
        }
        limit = dst;
        limitGrid = v;
        return true;
    }

    public void endLimit() {
        limit = null;
        limitGrid = null;
    }

    // At high frequencies every sample visits a new cell. Walk only the demanded
    // Y coordinates and don't construct either face for an invisible voxel.
    public boolean addVisible(short[] pairs, SampleBuffer dst, SamplingRegion volume, float amplitude) {
        if (dst != limit || volume != limitGrid) return false;
        int sx = volume.sizeX(), sy = volume.sizeY(), sz = volume.sizeZ();
        if (x.runs != sx || z.runs != sz || y.runs != sy) return false;
        float[] output = dst.getElems();
        for (int ix = 0, col = 0; ix < sx; ++ix) {
            int px = pair(pairs, x.cells[ix]);
            for (int k = 0; k < sy; ++k) {
                int py = y.cells[k];
                xyPairs[k] = pair(pairs, (px & 255) + py) | (pair(pairs, (px >>> 8) + py) << 16);
            }
            for (int iz = 0; iz < sz; ++iz, ++col) {
                int cellZ = z.cells[iz];
                float x0 = x.near[ix], x1 = x.far[ix], z0 = z.near[iz], z1 = z.far[iz];
                for (long mask = live[col]; mask != 0; mask &= mask - 1) {
                    int iy = Long.numberOfTrailingZeros(mask);
                    int xy = xyPairs[iy];
                    int lo = face(pairs, xy & 255, (xy >>> 16) & 255, cellZ);
                    int hi = face(pairs, (xy >>> 8) & 255, xy >>> 24, cellZ);
                    float y0 = y.near[iy], y1 = y.far[iy];
                    output[col * sy + iy] += amplitude * MathHelper.lerp3(x.fade[ix], y.fade[iy], z.fade[iz],
                            volumeDot((lo << 2) & 60, x0, z0, y0), volumeDot((lo >>> 2) & 60, x1, z0, y0),
                            volumeDot((hi << 2) & 60, x0, z0, y1), volumeDot((hi >>> 2) & 60, x1, z0, y1),
                            volumeDot((lo >>> 6) & 60, x0, z1, y0), volumeDot((lo >>> 10) & 60, x1, z1, y0),
                            volumeDot((hi >>> 6) & 60, x0, z1, y1), volumeDot((hi >>> 10) & 60, x1, z1, y1));
                }
            }
        }
        return true;
    }

    private static float volumeDot(int g, float x, float z, float y) {
        return dotXz(g, x, z) + GRADIENTS[g + 1] * y;
    }

    public void addTile(short[] pairs, float[] output, int base, int strideX, int strideZ, float amplitude) {
        Axis x = this.x;
        Axis y = this.y;
        Axis z = this.z;
        boolean constantY = y.isConstant();
        for (int cx = 0; cx < x.runs; ++cx) {
            int px = pair(pairs, x.cells[cx]);
            int px0 = px & 255;
            int px1 = px >>> 8;
            for (int cy = 0; cy < y.runs; ++cy) {
                int py = y.cells[cy];
                this.xyPairs[cy] = pair(pairs, px0 + py) | (pair(pairs, px1 + py) << 16);
            }
            for (int cz = 0; cz < z.runs; ++cz) {
                this.resolveFaces(pairs, z.cells[cz]);
                for (int ix = x.starts[cx]; ix < x.starts[cx + 1]; ++ix) {
                    float x0 = x.near[ix];
                    float x1 = x.far[ix];
                    float fadeX = x.fade[ix];
                    for (int iz = z.starts[cz]; iz < z.starts[cz + 1]; ++iz) {
                        this.addColumn(output, base + ix * strideX + iz * strideZ, amplitude, constantY,
                                x0, x1, fadeX, z.near[iz], z.far[iz], z.fade[iz]);
                    }
                }
            }
        }
    }

    private void resolveFaces(short[] pairs, int cellZ) {
        int previousUpper = 0;
        int previousUpperCell = -1;
        for (int cy = 0; cy < this.y.runs; ++cy) {
            int cellY = this.y.cells[cy];
            int xy = this.xyPairs[cy];
            int lo = cellY == previousUpperCell ? previousUpper
                    : face(pairs, xy & 255, (xy >>> 16) & 255, cellZ);
            int hi = face(pairs, (xy >>> 8) & 255, xy >>> 24, cellZ);
            this.gradients[cy] = lo | (hi << 16);
            previousUpper = hi;
            previousUpperCell = (cellY + 1) & 255;
        }
    }

    private void addColumn(float[] output, int base, float amplitude, boolean constantY,
                           float x0, float x1, float fadeX, float z0, float z1, float fadeZ) {
        Axis y = this.y;
        int previousUpper = -1;
        float xz010 = 0, xz110 = 0, xz011 = 0, xz111 = 0;
        float gy010 = 0, gy110 = 0, gy011 = 0, gy111 = 0;
        for (int cy = 0; cy < y.runs; ++cy) {
            int cell = this.gradients[cy];
            int lo = cell & 0xffff;
            int hi = cell >>> 16;
            float xz000, xz100, xz001, xz101;
            float gy000, gy100, gy001, gy101;
            if (lo == previousUpper) {
                xz000 = xz010;
                xz100 = xz110;
                xz001 = xz011;
                xz101 = xz111;
                gy000 = gy010;
                gy100 = gy110;
                gy001 = gy011;
                gy101 = gy111;
            } else {
                int g000 = (lo << 2) & 60;
                int g100 = (lo >>> 2) & 60;
                int g001 = (lo >>> 6) & 60;
                int g101 = (lo >>> 10) & 60;
                xz000 = dotXz(g000, x0, z0);
                xz100 = dotXz(g100, x1, z0);
                xz001 = dotXz(g001, x0, z1);
                xz101 = dotXz(g101, x1, z1);
                gy000 = GRADIENTS[g000 + 1];
                gy100 = GRADIENTS[g100 + 1];
                gy001 = GRADIENTS[g001 + 1];
                gy101 = GRADIENTS[g101 + 1];
            }
            int g010 = (hi << 2) & 60;
            int g110 = (hi >>> 2) & 60;
            int g011 = (hi >>> 6) & 60;
            int g111 = (hi >>> 10) & 60;
            xz010 = dotXz(g010, x0, z0);
            xz110 = dotXz(g110, x1, z0);
            xz011 = dotXz(g011, x0, z1);
            xz111 = dotXz(g111, x1, z1);
            gy010 = GRADIENTS[g010 + 1];
            gy110 = GRADIENTS[g110 + 1];
            gy011 = GRADIENTS[g011 + 1];
            gy111 = GRADIENTS[g111 + 1];
            previousUpper = hi;

            int start = y.starts[cy];
            int end = y.starts[cy + 1];
            int sampleEnd = constantY ? start + 1 : end;
            float addition = 0.0f;
            for (int iy = start; iy < sampleEnd; ++iy) {
                float y0 = y.near[iy];
                float y1 = y.far[iy];
                // Vanilla volume dots sum X/Z first, unlike the scalar sampler.
                addition = amplitude * MathHelper.lerp3(fadeX, y.fade[iy], fadeZ,
                        xz000 + gy000 * y0, xz100 + gy100 * y0, xz010 + gy010 * y1, xz110 + gy110 * y1,
                        xz001 + gy001 * y0, xz101 + gy101 * y0, xz011 + gy011 * y1, xz111 + gy111 * y1);
                output[base + iy] += addition;
            }
            for (int iy = sampleEnd; iy < end; ++iy) {
                output[base + iy] += addition;
            }
        }
    }

    public static final class Axis {
        private final float[] near;
        private final float[] far;
        private final float[] fade;
        private final int[] cells;
        private final int[] starts;
        private int runs;

        private Axis(int capacity) {
            this.near = new float[capacity];
            this.far = new float[capacity];
            this.fade = new float[capacity];
            this.cells = new int[capacity];
            this.starts = new int[capacity + 1];
        }

        public int capacity() {
            return this.near.length;
        }

        public void reset() {
            this.runs = 0;
        }

        public void append(int index, int cell, float local, float fadeInput) {
            cell &= 255;
            if (this.runs == 0 || this.cells[this.runs - 1] != cell) {
                this.cells[this.runs] = cell;
                this.starts[this.runs++] = index;
            }
            this.near[index] = local;
            this.far[index] = local - 1.0f;
            this.fade[index] = MathHelper.perlinFade(fadeInput);
        }

        public void finish(int count) {
            this.starts[this.runs] = count;
        }

        private boolean isConstant() {
            if (this.runs != 1) {
                return false;
            }
            int value = Float.floatToRawIntBits(this.near[0]);
            int fade = Float.floatToRawIntBits(this.fade[0]);
            for (int i = 1, end = this.starts[1]; i < end; ++i) {
                if (value != Float.floatToRawIntBits(this.near[i]) || fade != Float.floatToRawIntBits(this.fade[i])) {
                    return false;
                }
            }
            return true;
        }
    }
}
