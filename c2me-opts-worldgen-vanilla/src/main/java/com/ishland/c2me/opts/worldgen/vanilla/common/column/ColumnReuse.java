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

package com.ishland.c2me.opts.worldgen.vanilla.common.column;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.vanilla.common.aquifer.column.ColumnAir;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.chunk.ChunkNoiseSampler;
import net.minecraft.world.gen.chunk.VerticalBlockSample;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;

import java.util.BitSet;

/** Partial column clearing needs every writer of the column to be known. */
public final class ColumnReuse {
    private ColumnReuse() {}

    // The column is written by getColumnSample and by its own methods.
    public static final boolean SUPPORTED = WorldgenMixins.unmodifiedExcept(ColumnReuse::knownMixin,
            VerticalBlockSample.class)
            // Clearing assumes the column loop ends at getMaxY's plain table entry.
            && WorldgenMixins.unmodified(ChunkNoiseSampler.class, "getColumnSample", "getMaxY");

    public static final boolean DIRECT = SUPPORTED && ColumnAir.SUPPORTED
            && WorldgenMixins.unmodified(SamplingRegion.class, SampleBuffer.class, PooledSampleBuffer.class);

    public static final boolean GROUP_LEVELS = DIRECT && ColumnAir.DIRECT_PAGES
            && WorldgenMixins.unmodified(BlockState.class, "is", "isAir");

    /** Fill the column after the game has prepared its height, slopes and fluid mask. */
    public interface Aquifer {
        void c2me$fillColumn(int x, int z, int bottom, int top, float[] densities, int offset,
                             BlockState[] states, BitSet fluidUpdates);
    }

    private static boolean knownMixin(String name) {
        return switch (name) {
            case "com.ishland.c2me.opts.worldgen.vanilla.mixin.column.ColumnStates",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.column.MixinColumnReuse",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.aquifer.column.MixinNoiseChunk",
                 "com.ishland.c2me.opts.allocs.mixin.object_pooling_caching.MixinChunkNoiseSampler",
                 "com.ishland.c2me.base.mixin.access.IChunkNoiseSampler" -> true;
            default -> false;
        };
    }
}
