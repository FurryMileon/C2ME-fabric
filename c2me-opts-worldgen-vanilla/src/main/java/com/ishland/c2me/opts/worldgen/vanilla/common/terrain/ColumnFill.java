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

package com.ishland.c2me.opts.worldgen.vanilla.common.terrain;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.common.fluid.DryState;
import com.ishland.c2me.opts.worldgen.vanilla.common.surface.SurfaceRuleProgram;
import com.ishland.c2me.opts.worldgen.vanilla.mixin.terrain.CarvingMaskAccess;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.fluid.FluidState;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.collection.PackedIntegerArray;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.HeightLimitView;
import net.minecraft.world.chunk.ArrayPalette;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.PaletteProvider;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.gen.carver.CarvingMask;
import net.minecraft.world.gen.chunk.AquiferSampler;
import net.minecraft.world.gen.chunk.VerticalBlockSample;
import net.minecraft.world.gen.surfacebuilder.BlockStateRule;
import net.minecraft.world.gen.surfacebuilder.MaterialRuleContext;
import net.minecraft.world.gen.surfacebuilder.SurfaceSampler;

import java.util.BitSet;

/**
 * SurfaceSampler.populateAquifers for the columns of one chunk, with runs that need no per-position work placed
 * as spans of a {@link FillableSection}.
 */
public final class ColumnFill {
    // Replaces populateAquifers and its writes; a run of uniform ground skips the per-block calls.
    // fillChunk drives the columns, so whatever another mod adds there turns this off.
    private static final boolean PLAIN = WorldgenMixins.unmodified(SurfaceSampler.class, "fillChunk",
            "populateAquifers", "setState")
            & WorldgenMixins.unmodified(MaterialRuleContext.class, "initHorizontalContext", "initVerticalContext",
            "getStoneDepthAbove", "getStoneDepthBelow", "getBlockY", "getRunDepth", "getSecondaryDepth",
            "estimateSurfaceHeight")
            & WorldgenMixins.unmodified(VerticalBlockSample.class, "getState", "getY", "getMaxSetIndex",
            "getUppermostExplicitBlock", "needsFluidUpdate")
            & WorldgenMixins.unmodified(ProtoChunk.class, "getHeightLimitView", "getBottomY", "getHeight",
            "getTopYInclusive", "getSection", "getSectionArray", "getSectionIndex", "getBottomSectionCoord")
            // A span stands for ChunkSection.setBlockState: the container swap and the counting of each block.
            & SectionWrites.SUPPORTED
            & WorldgenMixins.unmodified(ChunkSection.class, "getBlockStateContainer")
            & WorldgenMixins.unmodified(PalettedContainer.class, "swap", "swapUnsafe", "lock", "unlock")
            & WorldgenMixins.unmodified(BlockState.class, "isAir", "hasRandomTicks", "getFluidState")
            & WorldgenMixins.unmodified(FluidState.class, "isEmpty", "hasRandomTicks")
            & WorldgenMixins.unmodified(PalettedContainer.Data.class, ArrayPalette.class, PackedIntegerArray.class)
            & WorldgenMixins.unmodified(PaletteProvider.class.getNestMembers())
            & WorldgenMixins.unmodified(CarvingMask.class, "getColumn", "getIndexXz", "getBottomY", "getTopY")
            & WorldgenMixins.unmodified(CarvingMask.Column.class, "get");
    private static final boolean PLAIN_TAGS = WorldgenMixins.unmodified(BlockState.class, "isIn");

    private final Chunk chunk;
    private final ChunkSection[] sections; // the chunk's own array, so a replaced section is seen
    private final int bottomSection;
    private final int minY, maxY;
    private final long[] carved; // the carving mask's words, null when nothing is carved
    private final int carvedBottom, carvedHeight;
    private BlockState tested;
    private boolean uncarvable;

    private ColumnFill(Chunk chunk, CarvingMask carving) {
        this.chunk = chunk;
        this.sections = chunk.getSectionArray();
        this.bottomSection = chunk.getBottomSectionCoord();
        HeightLimitView height = chunk.getHeightLimitView();
        this.minY = height.getBottomY();
        this.maxY = height.getTopYInclusive();
        BitSet bits = carving == null ? null : ((CarvingMaskAccess) carving).c2me$bits();
        this.carved = bits == null || bits.isEmpty() ? null : bits.toLongArray();
        this.carvedBottom = carving == null ? 0 : carving.getBottomY();
        this.carvedHeight = carving == null ? 0 : carving.getTopY() - this.carvedBottom + 1;
    }

    /** Null when vanilla has to fill this chunk. */
    public static ColumnFill create(Chunk chunk, CarvingMask carving) {
        return PLAIN && chunk.getClass() == ProtoChunk.class
                && (carving == null || carving.getClass() == CarvingMask.class) ? new ColumnFill(chunk, carving) : null;
    }

    public void fill(VerticalBlockSample sample, int x, int z, AquiferSampler aquifer, MaterialRuleContext context,
                     BlockStateRule rule, BlockPos.Mutable pos) {
        Chunk chunk = this.chunk;
        pos.setX(x).setZ(z);
        int localX = x & 15;
        int localZ = z & 15;
        int minY = this.minY;
        int maxY = this.maxY;
        context.initHorizontalContext(x, z, sample.getDydx(), sample.getDydz());
        SurfaceRuleProgram.UniformRule uniform = rule instanceof SurfaceRuleProgram.UniformRule u ? u : null;
        int stoneDepthAbove = 0;
        int fluidHeight = Integer.MIN_VALUE;
        int groundBottom = Integer.MAX_VALUE;
        boolean uncovered = false;
        int column = (localX << 4 | localZ) * this.carvedHeight;
        int i = sample.getMaxSetIndex();
        // The highest carved height of this column that is still ahead.
        int nextCarved = i < 0 ? Integer.MIN_VALUE : this.carvedAtOrBelow(column, sample.getY(i));
        for (; i >= 0; i--) {
            int y = sample.getY(i);
            boolean inside = y >= minY && y <= maxY;
            boolean carved = y == nextCarved;
            if (carved) nextCarved = this.carvedAtOrBelow(column, y - 1);
            BlockState material = sample.getState(i);
            if (material == VerticalBlockSample.AIR) {
                stoneDepthAbove = 0;
                fluidHeight = Integer.MIN_VALUE;
                uncovered &= carved;
                continue;
            }
            if (material != VerticalBlockSample.GROUND) {
                if (fluidHeight == Integer.MIN_VALUE) fluidHeight = y + 1;
                uncovered &= carved;
                if (!inside) continue;
                int low = i;
                while (low > 0 && sample.getState(low - 1) == material) {
                    int below = sample.getY(low - 1);
                    if (below < minY || below == nextCarved) break;
                    low--;
                }
                if (low != i) uncovered = false;
                this.place(localX, localZ, sample.getY(low), y, material);
                for (; i >= low; i--) {
                    if (sample.needsFluidUpdate(i)) chunk.markBlockForPostProcessing(pos.setY(sample.getY(i)));
                }
                i = low;
                continue;
            }
            if (i <= groundBottom) groundBottom = sample.getUppermostExplicitBlock(i);
            stoneDepthAbove++;
            if (!inside) continue;
            if (uniform != null && !carved && !uncovered) {
                int bandBottom = uniform.uniformBottom(y, stoneDepthAbove, y - i + Math.max(groundBottom, 0), fluidHeight);
                if (bandBottom <= y) {
                    BlockState state = uniform.uniformState(y);
                    if (dry(state)) {
                        int startY = y - i;
                        int lowest = Math.max(Math.max(groundBottom, 0), Math.max(bandBottom, minY) - startY);
                        if (nextCarved >= startY) lowest = Math.max(lowest, nextCarved + 1 - startY);
                        this.place(localX, localZ, startY + lowest, y, state);
                        stoneDepthAbove += i - lowest;
                        i = lowest;
                        continue;
                    }
                }
            }
            int stoneDepthBelow = i - groundBottom + 1;
            context.initVerticalContext(stoneDepthAbove, stoneDepthBelow, fluidHeight, y);
            BlockState state = rule.tryApply(x, y, z);
            if (carved && (state == null || !this.uncarvable(state))) {
                BlockState open = aquifer.apply(x, y, z, 0.0);
                if (open == VerticalBlockSample.AIR) {
                    uncovered |= stoneDepthAbove == 1;
                    continue;
                }
                if (open != VerticalBlockSample.GROUND) {
                    uncovered |= stoneDepthAbove == 1;
                    this.place(localX, localZ, y, y, open);
                    if (aquifer.needsFluidTick()) chunk.markBlockForPostProcessing(pos.setY(y));
                    continue;
                }
            }
            if (uncovered) {
                if (state != null && state.is(Blocks.DIRT)) {
                    context.initVerticalContext(1, stoneDepthBelow, fluidHeight, y);
                    state = rule.tryApply(x, y, z);
                }
                uncovered = false;
            }
            if (state == null) continue;
            this.place(localX, localZ, y, y, state);
            if (!dry(state)) chunk.markBlockForPostProcessing(pos.setY(y));
        }
    }

    // SurfaceSampler.setState for every height from top down to bottom; x and z are section-local.
    private void place(int x, int z, int bottom, int top, BlockState state) {
        for (int y = top; y >= bottom; ) {
            ChunkSection section = this.sections[(y >> 4) - this.bottomSection];
            int low = Math.max(bottom, y & ~15);
            if (section.getClass() == ChunkSection.class
                    && ((FillableSection) section).c2me$fillSpan(x, z, low & 15, y & 15, state)) {
                y = low - 1;
            } else {
                section.setBlockState(x, y-- & 15, z, state, false);
            }
        }
    }

    // Integer.MIN_VALUE when there is none. column is the column's first bit in the mask.
    private int carvedAtOrBelow(int column, int y) {
        long[] words = this.carved;
        int top = Math.min(y - this.carvedBottom, this.carvedHeight - 1);
        if (words == null || top < 0) return Integer.MIN_VALUE;
        int last = column + top;
        int word = last >>> 6;
        long bits = 0L;
        if (word < words.length) {
            bits = words[word] & -1L >>> (63 - (last & 63));
        } else {
            word = words.length;
        }
        while (bits == 0L) {
            if (--word < column >>> 6) return Integer.MIN_VALUE;
            bits = words[word];
        }
        int found = (word << 6) + 63 - Long.numberOfLeadingZeros(bits);
        return found < column ? Integer.MIN_VALUE : found - column + this.carvedBottom;
    }

    // Blocks.is(tag) is a hash lookup; carved ground is mostly one state after another.
    // The memo lasts one fillChunk, so a tag reload is picked up by the next chunk.
    private boolean uncarvable(BlockState state) {
        if (!PLAIN_TAGS || state != this.tested) {
            this.uncarvable = state.isIn(BlockTags.UNCARVABLE);
            this.tested = state;
        }
        return this.uncarvable;
    }

    private static boolean dry(BlockState state) {
        FluidState fluid = state.getFluidState();
        return DryState.known(fluid) || fluid.isEmpty();
    }
}
