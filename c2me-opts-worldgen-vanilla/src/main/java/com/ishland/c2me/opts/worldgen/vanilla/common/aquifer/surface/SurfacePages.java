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

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.chunk.AquiferSampler;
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
    private record Centre(long position, AquiferSampler.Config config, AquiferSampler.FluidLevelSampler picker,
                          AquiferSampler.FluidLevel value) {}
    private final AtomicReferenceArray<Centre> centres = new AtomicReferenceArray<>(4096);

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
        return this.page(Math.floorDiv(x, SPAN), Math.floorDiv(z, SPAN)).values[index(x, z)];
    }

    private static int index(int x, int z) {
        return (x >> 2 & (SIDE - 1)) * SIDE + (z >> 2 & (SIDE - 1));
    }

    /** One aquifer's surface levels. The chunk's prefill and its jittered
     * centres' neighbours cover at most 4 by 3 pages. Check coordinates
     * on each hit so larger volumes can reuse the same slots. */
    public static final class Window {
        private final SurfacePages source;
        private final Page[] local = new Page[16];

        public Window(SurfacePages source) {
            this.source = source;
        }

        public int level(int x, int z) {
            int px = Math.floorDiv(x, SPAN), pz = Math.floorDiv(z, SPAN);
            int slot = (px & 3) * 4 + (pz & 3);
            Page page = local[slot];
            if (page == null || page.x != px || page.z != pz) {
                local[slot] = page = source.page(px, pz);
            }
            // The low two bits of each coordinate never affect the page
            // or its index: negative coordinates round down to a quart too.
            return MathHelper.floor(page.values[index(x, z)]);
        }

        /** Neighbours in the same noise configuration ask for the same
         * centres. Only share positional levels for the same picker and
         * aquifer graph. The packed coordinate is the original vanilla key. */
        public AquiferSampler.FluidLevel centre(int x, int y, int z, AquiferSampler.Config config,
                                                AquiferSampler.FluidLevelSampler picker,
                                                Operation<AquiferSampler.FluidLevel> original) {
            int hash = (x >> 4) * 0x9e3779b9 + Math.floorDiv(y, 12) * 0x137abcd + (z >> 4) * 0x3baa361;
            int slot = hash & (source.centres.length() - 1);
            long position = BlockPos.asLong(x, y, z);
            Centre hit = source.centres.getAcquire(slot);
            if (hit != null && hit.position == position && hit.config == config && hit.picker == picker) {
                return hit.value;
            }
            AquiferSampler.FluidLevel value = original.call(x, y, z);
            source.centres.setRelease(slot, new Centre(position, config, picker, value));
            return value;
        }

        public int maximum(int minX, int minZ, int maxX, int maxZ) {
            int peak = Integer.MIN_VALUE;
            for (int x = minX >> 2; x <= maxX >> 2; x++) {
                for (int z = minZ >> 2; z <= maxZ >> 2; z++) {
                    peak = Math.max(peak, level(x << 2, z << 2));
                }
            }
            return peak;
        }
    }

    // Threads which miss the same page compute equal values, and either copy may stay.
    private Page page(int pageX, int pageZ) {
        int slot = (pageX & (GRID - 1)) * GRID + (pageZ & (GRID - 1));
        Page hit = this.pages.getAcquire(slot);
        if (hit != null && hit.x == pageX && hit.z == pageZ) return hit;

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
        Page filled = new Page(pageX, pageZ, page);
        this.pages.setRelease(slot, filled);
        return filled;
    }
}
