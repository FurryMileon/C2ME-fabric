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
import net.minecraft.block.MultifaceBlock;
import net.minecraft.block.entity.SculkSpreadManager;
import net.minecraft.util.Util;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.ChunkRegion;

/** Resolves whether the sculk shortcuts can stand in for unmodified vanilla calls. */
public final class WorldgenHooks {
    private WorldgenHooks() {}

    // Generation can omit event bookkeeping only when neither its inputs nor its sink were changed.
    public static final boolean VANILLA_EVENTS = WorldgenMixins.unmodified(ChunkRegion.class, "syncWorldEvent")
            & WorldgenMixins.unmodified(SculkSpreadManager.class, "tick", "isWorldGen")
            & WorldgenMixins.unmodified(SculkSpreadManager.Cursor.class, "getPos", "getFaces", "merge", "isTooFarFrom")
            & WorldgenMixins.unmodified(BlockPos.class, "hashCode", "equals")
            & WorldgenMixins.unmodified(MultifaceBlock.class, "directionsToFlag");

    // Reusing the offset list assumes vanilla's shuffle and spread methods.
    public static final boolean PLAIN_SHUFFLE = WorldgenMixins.unmodified(Util.class, "copyShuffled")
            & WorldgenMixins.unmodified(SculkSpreadManager.Cursor.class, "shuffleOffsets", "getSpreadPos");
}
