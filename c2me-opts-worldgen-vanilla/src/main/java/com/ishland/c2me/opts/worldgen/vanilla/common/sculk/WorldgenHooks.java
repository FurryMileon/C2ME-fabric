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

package com.ishland.c2me.opts.worldgen.vanilla.common.sculk;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.MultifaceBlock;
import net.minecraft.block.MultifaceGrower;
import net.minecraft.block.SculkVeinBlock;
import net.minecraft.block.entity.SculkSpreadManager;
import net.minecraft.fluid.EmptyFluid;
import net.minecraft.fluid.Fluid;
import net.minecraft.fluid.FluidState;
import net.minecraft.state.State;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3i;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.WorldAccess;
import net.minecraft.world.WorldView;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.PalettedContainer;

/** Do not skip a read or a level event if a mod can observe it. Resolve once, off the placement loop. */
public final class WorldgenHooks {
    private WorldgenHooks() {}

    private static final boolean PLAIN_REGION = WorldgenMixins.unmodified(ChunkRegion.class, StructureWorldAccess.class,
            WorldAccess.class, BlockPos.class, Vec3i.class, MultifaceBlock.class);
    public static final boolean PLAIN_EVENTS = PLAIN_REGION
            && WorldgenMixins.unmodified(SculkSpreadManager.class, SculkSpreadManager.Cursor.class);
    public static final boolean PLAIN_READS = PLAIN_REGION && plainVeinConfig()
            && WorldgenMixins.unmodified(WorldView.class, MultifaceGrower.LichenGrowChecker.class,
                    ChunkSection.class, PalettedContainer.class, State.class, BlockState.class,
                    AbstractBlock.AbstractBlockState.class, FluidState.class, Fluid.class, EmptyFluid.class);

    private static boolean plainVeinConfig() {
        try {
            return WorldgenMixins.unmodified(SculkVeinBlock.class.getDeclaredClasses());
        } catch (LinkageError | TypeNotPresentException unavailable) {
            return false;
        }
    }
}
