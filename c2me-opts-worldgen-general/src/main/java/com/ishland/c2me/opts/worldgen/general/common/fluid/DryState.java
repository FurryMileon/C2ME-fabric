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

package com.ishland.c2me.opts.worldgen.general.common.fluid;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import net.minecraft.fluid.EmptyFluid;
import net.minecraft.fluid.Fluid;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.gen.surfacebuilder.SurfaceSampler;

/** Only the stock empty state's identity proves a dry write. Never classify mod fluids by exclusion. */
public final class DryState {
    private DryState() {}

    private static final FluidState EMPTY = Fluids.EMPTY.getClass() == EmptyFluid.class
            && WorldgenMixins.unmodified(FluidState.class, Fluid.class, EmptyFluid.class, ChunkSection.class, SurfaceSampler.class)
            && Fluids.EMPTY.getDefaultState().getClass() == FluidState.class
            && Fluids.EMPTY.getDefaultState().getFluid() == Fluids.EMPTY ? Fluids.EMPTY.getDefaultState() : null;

    public static boolean known(FluidState state) {
        return EMPTY != null && state == EMPTY;
    }
}
