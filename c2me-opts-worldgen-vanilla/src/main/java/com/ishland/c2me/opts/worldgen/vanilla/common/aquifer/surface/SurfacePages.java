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

package com.ishland.c2me.opts.worldgen.vanilla.common.aquifer.surface;

import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.densityfunction.DensityFunction;
import net.minecraft.world.gen.sampler.ContextualSamplerProvider;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.Sampler;
import net.minecraft.world.gen.sampler.SamplingContext;

import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * The surface level sampler of one world, evaluated a page of quart columns at a time. Aquifers ask for the
 * columns of their own prefill and of fluid centres beyond it, mostly columns that neighbouring chunks ask
 * for as well. A page is one volume filled in a context of its own, so it is computed once for all of them.
 * <p>
 * Only for graphs {@code SurfaceGraph.shares} accepts: there the value of a column does not depend on the
 * volume it was computed in.
 */
public final class SurfacePages implements Sampler {
    private static final int SIDE = 8; // quart columns
    private static final int SPAN = SIDE * 4; // blocks
    private static final int GRID = 64; // pages per axis, a power of two

    public interface Owner {
        SurfacePages c2me$surfacePages(DensityFunction surfaceLevel);
    }

    /** The samplers of one chunk, with the surface level read from pages. */
    public record Samplers(ContextualSamplerProvider vanilla, DensityFunction surfaceLevel, SurfacePages pages)
            implements ContextualSamplerProvider {
        @Override
        public Sampler.Contextual getSampler(DensityFunction function) {
            Sampler.Contextual sampler = this.vanilla.getSampler(function);
            return function == this.surfaceLevel ? new Sampler.Contextual(this.pages, sampler.context()) : sampler;
        }
    }

    private final DensityFunction function;
    private final Sampler source;
    // An immutable snapshot per slot. Moving one page evicts only that slot, not
    // every worker's neighbourhood. The full coordinates distinguish wrapped slots.
    private record Page(int x, int z, float[] values) {}
    private final AtomicReferenceArray<Page> pages = new AtomicReferenceArray<>(GRID * GRID);

    public SurfacePages(DensityFunction function, Sampler source) {
        this.function = function;
        this.source = source;
    }

    public boolean of(DensityFunction function) {
        return this.function == function;
    }

    @Override
    public void fill(SamplingContext context, SampleBuffer output, SamplingRegion region) {
        for (int x = 0; x < region.sizeX(); x++) {
            for (int z = 0; z < region.sizeZ(); z++) {
                for (int y = 0; y < region.sizeY(); y++) {
                    output.set(region.getIndex(x, y, z),
                            this.sample(context, region.translateX(x), region.translateY(y), region.translateZ(z)));
                }
            }
        }
    }

    @Override
    public float sample(SamplingContext context, int x, int y, int z) {
        if (y != 0 || ((x | z) & 3) != 0) return this.source.sample(context, x, y, z);
        return this.page(Math.floorDiv(x, SPAN), Math.floorDiv(z, SPAN))[(x >> 2 & SIDE - 1) * SIDE + (z >> 2 & SIDE - 1)];
    }

    // Threads which miss the same page compute equal values, and either copy may stay.
    private float[] page(int pageX, int pageZ) {
        int slot = (pageX & (GRID - 1)) * GRID + (pageZ & (GRID - 1));
        Page hit = this.pages.getAcquire(slot);
        if (hit != null && hit.x == pageX && hit.z == pageZ) return hit.values;

        SamplingContext context = SamplingContext.builder().cached().build();
        SamplingRegion region = new SamplingRegion(SIDE, 1, SIDE, pageX * SPAN, 0, pageZ * SPAN, 4, 1, 4);
        float[] page = new float[SIDE * SIDE];
        try (PooledSampleBuffer buffer = context.allocateBufferFor(region)) {
            this.source.fill(context, buffer, region);
            for (int x = 0; x < SIDE; x++) {
                for (int z = 0; z < SIDE; z++) {
                    page[x * SIDE + z] = buffer.get(region.getIndex(x, 0, z));
                }
            }
        } finally {
            context.clearCaches();
        }
        this.pages.setRelease(slot, new Page(pageX, pageZ, page));
        return page;
    }
}
