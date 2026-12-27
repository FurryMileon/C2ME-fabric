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

package com.ishland.c2me.opts.worldgen.vanilla.common.veins;

import com.ishland.c2me.base.mixin.density.SamplerArena;
import com.ishland.c2me.opts.worldgen.vanilla.common.surface.OreWitness;
import net.minecraft.SharedConstants;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.densityfunction.RangeChoiceDensityFunction;
import net.minecraft.world.gen.sampler.CachingSampler;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.SampleBufferPool;
import net.minecraft.world.gen.sampler.SampleBufferProvider;
import net.minecraft.world.gen.sampler.Sampler;
import net.minecraft.world.gen.sampler.SamplingContext;
import net.minecraft.world.gen.surfacebuilder.BlockStateRule;
import net.minecraft.world.gen.surfacebuilder.MaterialRuleContext;

/** One immutable volume of results per pair of matched iron/copper rules. */
public final class VeinField {
    public interface Owner {
        boolean c2me$canDefer();
        VeinField c2me$veins();
        void c2me$defer(VeinField field);
    }

    private static final long[] EMPTY = new long[0];
    private static final float[] EDGE = new float[114];
    private static final float[] CELL_LIMIT = new float[15];
    private static final float[] KNOT_LIMIT = new float[16];
    static {
        for (int i = 4; i < EDGE.length; i++) {
            int distance = i < 64 ? Math.min(56 - i, i - 4) : Math.min(114 - i, i - 64);
            EDGE[i] = Math.clamp(distance, 0, 20) * 0.01f + -0.2f;
        }
        for (int k = 0; k < CELL_LIMIT.length; k++) {
            float threshold = Float.POSITIVE_INFINITY;
            if (k != 7) {
                for (int y = Math.max(4, k * 8); y < Math.min(EDGE.length, k * 8 + 8); y++) {
                    threshold = Math.min(threshold, 0.4f - EDGE[y]);
                }
            }
            CELL_LIMIT[k] = threshold - 0x1p-12f;
        }
        // A knot can enable either adjacent cell. Cell 7 is the gap
        // between iron and copper, so a knot only needs one sign.
        for (int k = 0; k < KNOT_LIMIT.length; k++) {
            KNOT_LIMIT[k] = Math.min(CELL_LIMIT[Math.max(0, k - 1)], CELL_LIMIT[Math.min(14, k)]);
        }
    }

    private final CachingSampler mask, toggle;
    private final SamplingRegion volume;
    private final float[] knots;
    private final long[] candidates;
    // Only the owning SamplerContext touches this short queue during rule compilation.
    private final Sampler[] deferred = new Sampler[3];
    private int count;

    public static VeinField bind(Sampler.Contextual bound, SamplingRegion v) {
        if (SharedConstants.DEBUG_ENABLE_FARLANDS || v.sizeX() != 16 || v.sizeZ() != 16
                || v.minBlockY() != -64 || v.sizeY() < 121 || v.sizeY() > 384
                || ((v.minBlockX() | v.minBlockZ()) & 15) != 0
                || v.stepBlockX() != 1 || v.stepBlockY() != 1 || v.stepBlockZ() != 1) return null;
        SamplingContext ctx = bound.context();
        if (ctx.getClass() != SamplingContext.class || !(ctx instanceof Owner owner) || !owner.c2me$canDefer()) return null;
        SampleBufferProvider arena = ((SamplerArena) ctx).c2me$volumeArena();
        if (arena != SampleBufferProvider.UNPOOLED && arena.getClass() != SampleBufferPool.class) return null;
        VeinField field = owner.c2me$veins();
        if (field != null && (field.volume != v || field.count == field.deferred.length)) return null;
        if (bound.sampler() instanceof RangeChoiceDensityFunction.VariableSampler range) {
            CachingSampler mask = VeinPattern.mask(range);
            if (mask == null) return null;
            if (field == null) {
                field = VeinPattern.build(mask, bound, v);
                if (field == null) return null;
                owner.c2me$defer(field);
            } else if (mask != field.mask) return null;
        } else if (field == null || !VeinPattern.richness(bound.sampler(), field.toggle)) return null;
        field.deferred[field.count++] = bound.sampler();
        return field;
    }

    VeinField(CachingSampler mask, CachingSampler toggle, SamplingRegion v, SamplingContext context,
              Sampler sign, Sampler a, Sampler b) {
        this.mask = mask;
        this.toggle = toggle;
        this.volume = v;
        // Only -64..56 can have non-constant knots. Above that the toggle is exactly zero.
        SamplingRegion coarse = new SamplingRegion(5,16,5,v.minBlockX(),-64,v.minBlockZ(),4,8,4);
        SampleBuffer field = SampleBuffer.withCount(coarse.getVolume());
        sign.fill(context, field, coarse);
        this.knots = field.getElems();
        long[] live = candidates(knots);
        if (live != EMPTY) {
            try (var scratch = context.allocateBufferFor(coarse)) {
                // Neither shape noise is needed on an empty field. Reuse the same
                // temporary area, and do not request the second after the last miss.
                a.fill(context, scratch, coarse);
                if (!filter(live, scratch.getElems())) live = EMPTY;
                else {
                    b.fill(context, scratch, coarse);
                    if (!filter(live, scratch.getElems())) live = EMPTY;
                }
            }
        }
        this.candidates = live;
    }

    private static float xz(float[] field, int x, int z, int k) {
        int at = (((x >>> 2) * 5 + (z >>> 2)) << 4) + k;
        float u = (x & 3) * 0.25f, w = (z & 3) * 0.25f;
        float near = (1 - u) * field[at] + u * field[at + 80];
        float far = (1 - u) * field[at + 16] + u * field[at + 96];
        return (1 - w) * near + w * far;
    }

    private static float sample(float[] field, int col, int dy) {
        int k = dy >>> 3, x = col >>> 4, z = col & 15;
        float lo = xz(field, x, z, k);
        float hi = k == 15 ? 0 : xz(field, x, z, k + 1);
        return lo + ((hi - lo) * 0.125f) * (dy & 7);
    }

    private static int knotMask(float[] field, int offset) {
        int mask = 0;
        for (int k = 0; k < 16; k++) {
            // When all eight signed corners are in [-8,limit], the exact
            // trilinear result cannot exceed limit. Each float operation
            // on these values errs by at most 2^-20, including the Y
            // subtraction (range [-16,16]). The 2^-12 margin also covers
            // rounding the edge test. Outside the proof use the exact loop.
            float value = k < 8 ? -field[offset + k] : field[offset + k];
            if (!(value >= -8 && value <= KNOT_LIMIT[k])) mask |= 1 << k;
        }
        return mask;
    }

    private static long[] candidates(float[] field) {
        long[] flags = EMPTY;
        for (int x = 0; x < 16; x += 4) {
            int base = (x >>> 2) * 80;
            int near = knotMask(field, base) | knotMask(field, base + 80);
            for (int z = 0; z < 16; z += 4) {
                base += 16;
                int far = knotMask(field, base) | knotMask(field, base + 80);
                int corners = near | far;
                near = far;
                // One bit per 4x8x4 cell. Lane 7 is the gap between iron and copper.
                for (int cells = (corners | (corners >>> 1)) & 0x7f7f; cells != 0; cells &= cells - 1) {
                    int k = Integer.numberOfTrailingZeros(cells);
                    for (int dx = x; dx < x + 4; dx++) {
                        for (int dz = z; dz < z + 4; dz++) {
                            long bits = column(field, dx, dz, k);
                            if (bits == 0) continue;
                            if (flags == EMPTY) flags = new long[512];
                            flags[(dx << 5) + (dz << 1) + (k >>> 3)] |= bits;
                        }
                    }
                }
            }
        }
        return flags;
    }

    private static long column(float[] field, int x, int z, int k) {
        float lo = xz(field, x, z, k);
        float step = (xz(field, x, z, k + 1) - lo) * 0.125f;
        // Bound the actual last rounded sample, not the next knot.
        float last = lo + step * 7;
        if ((k < 7 ? -Math.min(lo, last) : Math.max(lo, last)) <= CELL_LIMIT[k]) return 0;
        long bits = 0;
        for (int i = k == 0 ? 4 : 0, end = k == 14 ? 2 : 8; i < end; ++i) {
            float t = lo + step * i;
            if (t >= -0.4f && t < 0.4f) continue;
            int dy = k * 8 + i;
            float weight = ((k < 7 ? -t : t) + -0.4f) + EDGE[dy];
            if (weight >= 0 && weight < 1e6f) bits |= 1L << dy;
        }
        return bits;
    }

    private static boolean filter(long[] flags, float[] shape) {
        long any = 0;
        for (int word = 0; word < flags.length; ++word) {
            long live = flags[word];
            for (long bits = live; bits != 0; bits &= bits - 1) {
                int dy = ((word & 1) << 6) + Long.numberOfTrailingZeros(bits);
                if (Math.abs(sample(shape, word >>> 1, dy)) > 0.08f) live &= ~(1L << dy);
            }
            flags[word] = live;
            any |= live;
        }
        return any != 0;
    }

    public boolean uses(int id) { return mask.id() == id || toggle.id() == id; }

    // A later, independent consumer of these cache IDs must observe exactly the
    // volume that vanilla populated, not a fresh, differently rounded scalar sample.
    public void materialize(SamplingContext ctx) {
        try (var temp = ctx.allocateBufferFor(volume)) {
            for (int i = 0; i < count; i++) deferred[i].fill(ctx, temp, volume);
        }
    }

    public OreWitness witness(MaterialRuleContext context, BlockStateRule original) {
        return new OreWitness(context, volume, candidates, original);
    }

    public float density(int col, int dy, boolean copper) {
        if (dy >= 128 || (dy >= 64) != copper || candidates == EMPTY) return -1;
        return (candidates[(col << 1) + (dy >>> 6)] & (1L << dy)) != 0 ? 0.7f : -1;
    }

    public float richness(int col, int dy) {
        float t = dy < 128 ? sample(knots, col, dy) : 0;
        return Math.clamp(Math.abs(t), 0.4f, 0.6f) - 0.3f;
    }
}
