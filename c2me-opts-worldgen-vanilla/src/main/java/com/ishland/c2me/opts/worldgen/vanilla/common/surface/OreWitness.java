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

import net.minecraft.block.BlockState;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.surfacebuilder.BlockStateRule;
import net.minecraft.world.gen.surfacebuilder.MaterialRuleContext;

/** An exclusion proof for one already-sampled rule, valid only inside its owning context. */
public final class OreWitness implements BlockStateRule {
    public interface Grid {
        SamplingRegion c2me$volume();
        SampleBuffer c2me$buffer();
    }

    public interface Compact {
        OreWitness c2me$witness(BlockStateRule original);
    }

    private final MaterialRuleContext context;
    private final SamplingRegion volume;
    private final BlockStateRule original;
    // The certificate covers 64 positions of a single column. A set bit means
    // "call vanilla", not "place ore": richness, gap and RNG still run there.
    private final long[] live;
    private final int words;

    public static BlockStateRule link(MaterialRuleContext context, Grid grid, BlockStateRule original) {
        if (grid instanceof Compact compact) {
            OreWitness witness = compact.c2me$witness(original);
            if (witness != null) return witness;
        }
        SamplingRegion volume = grid.c2me$volume();
        SampleBuffer buffer = grid.c2me$buffer();
        if (volume == null || buffer == null || volume.stepBlockX() != 1 || volume.stepBlockZ() != 1
                || volume.stepBlockY() != 1 || volume.sizeY() < 64 || volume.sizeY() > 4096
                || (buffer.getClass() != SampleBuffer.class && buffer.getClass() != PooledSampleBuffer.class)
                || volume.getVolume() != buffer.count() || volume.getVolume() > 1 << 20) return original;
        return new OreWitness(context, volume, buffer.getElems(), original);
    }

    public OreWitness(MaterialRuleContext context, SamplingRegion volume, long[] candidates, BlockStateRule original) {
        this.context = context;
        this.volume = volume;
        this.original = original;
        this.words = 2;
        this.live = candidates.length == 0 ? null : candidates;
    }

    private OreWitness(MaterialRuleContext context, SamplingRegion volume, float[] values, BlockStateRule original) {
        this.context = context;
        this.volume = volume;
        this.original = original;
        int height = volume.sizeY();
        this.words = (height + 63) >>> 6;
        long[] masks = null;
        int columns = volume.sizeX() * volume.sizeZ();
        for (int col = 0, pos = 0; col < columns; ++col) {
            for (int y = 0; y < height; ++y, ++pos) {
                if (values[pos] <= 0.0f) continue;
                if (masks == null) masks = new long[columns * words];
                masks[col * words + (y >>> 6)] |= 1L << y;
            }
        }
        this.live = masks;
    }

    public boolean matchesGrid(OreWitness next) {
        return context == next.context && words == next.words && volume.equals(next.volume);
    }

    // Linked pairs use the same material context and volume. Most columns
    // cannot match either rule. Check the shared mask once before either call.
    boolean pairedMiss(OreWitness other) {
        if (live != other.live || volume.sizeX() != 16 || volume.sizeZ() != 16) return false;
        int dy = context.getBlockY() - volume.minBlockY();
        int dx = context.getBlockX() - volume.minBlockX();
        int dz = context.getBlockZ() - volume.minBlockZ();
        if ((dx | dz) >>> 4 != 0 || Integer.compareUnsigned(dy, volume.sizeY()) >= 0) return false;
        return live == null || (dy >>> 6) >= words || (live[((dx << 4) + dz) * words + (dy >>> 6)] & (1L << dy)) == 0L;
    }

    // Only a known miss can be shared. After a successful density check the
    // real evaluator may reenter worldgen, so re-read the second witness.
    public BlockState tryPair(OreWitness next, int x, int y, int z) {
        int dy = context.getBlockY() - volume.minBlockY();
        int dx = context.getBlockX() - volume.minBlockX();
        int dz = context.getBlockZ() - volume.minBlockZ();
        if (Integer.compareUnsigned(dy, volume.sizeY()) < 0 && Integer.compareUnsigned(dx, volume.sizeX()) < 0
                && Integer.compareUnsigned(dz, volume.sizeZ()) < 0) {
            if ((dy >>> 6) >= words || (live == null && next.live == null)) return null;
            int word = (dx * volume.sizeZ() + dz) * words + (dy >>> 6);
            long bit = 1L << dy;
            if (live == null || (live[word] & bit) == 0L) {
                return next.live == null || (next.live[word] & bit) == 0L ? null : next.original.tryApply(x,y,z);
            }
        }
        BlockState state = original.tryApply(x,y,z);
        return state != null ? state : next.tryApply(x,y,z);
    }

    // The lowest height in [bottom, top] from which up to top neither witness can match in the context's
    // column; above top if there is no such height. Both must share the grid.
    int missBottom(OreWitness other, int bottom, int top) {
        int minY = volume.minBlockY();
        int dy = top - minY;
        int dx = context.getBlockX() - volume.minBlockX();
        int dz = context.getBlockZ() - volume.minBlockZ();
        if (Integer.compareUnsigned(dy, volume.sizeY()) >= 0 || Integer.compareUnsigned(dx, volume.sizeX()) >= 0
                || Integer.compareUnsigned(dz, volume.sizeZ()) >= 0) return top + 1;
        bottom = Math.max(bottom, minY);
        if (live == null && other.live == null) return bottom;
        int column = (dx * volume.sizeZ() + dz) * words;
        for (int word = Math.min(dy >>> 6, words - 1), last = (bottom - minY) >>> 6; word >= last; word--) {
            long bits = (live == null ? 0L : live[column + word]) | (other.live == null ? 0L : other.live[column + word]);
            if (word == dy >>> 6) bits &= -1L >>> (63 - (dy & 63));
            if (bits != 0L) return Math.max(bottom, minY + (word << 6) + 64 - Long.numberOfLeadingZeros(bits));
        }
        return bottom;
    }

    @Override public BlockState tryApply(int x, int y, int z) {
        int dy = context.getBlockY() - volume.minBlockY();
        int dx = context.getBlockX() - volume.minBlockX();
        int dz = context.getBlockZ() - volume.minBlockZ();
        if (Integer.compareUnsigned(dy, volume.sizeY()) < 0 && Integer.compareUnsigned(dx, volume.sizeX()) < 0
                && Integer.compareUnsigned(dz, volume.sizeZ()) < 0) {
            if (live == null || (dy >>> 6) >= words) return null;
            int word = (dx * volume.sizeZ() + dz) * words + (dy >>> 6);
            if ((live[word] & (1L << dy)) == 0L) return null;
        }
        return original.tryApply(x, y, z);
    }
}
