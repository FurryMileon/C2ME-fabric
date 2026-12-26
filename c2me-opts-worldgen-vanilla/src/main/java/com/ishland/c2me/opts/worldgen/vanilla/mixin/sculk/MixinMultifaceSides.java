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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.sculk;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.vanilla.common.sculk.FaceSides;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.block.BlockState;
import net.minecraft.block.MultifaceBlock;
import net.minecraft.state.State;
import net.minecraft.util.math.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Vein growth and sculk cursors ask about faces constantly; each question walked the property map. */
@Mixin(value = MultifaceBlock.class, priority = 1000)
public abstract class MixinMultifaceSides {
    @Unique private static final boolean c2me$plainSides =
            WorldgenMixins.unmodified(MultifaceBlock.class, "hasDirection", "getProperty")
            & WorldgenMixins.unmodified(BlockState.class, "get")
            & WorldgenMixins.unmodified(State.class, "get");

    @WrapMethod(method = "hasDirection", require = 0, expect = 0)
    private static boolean c2me$cachedSide(BlockState state, Direction direction, Operation<Boolean> original) {
        return c2me$plainSides ? (((FaceSides) state).c2me$faceSides() >> direction.ordinal() & 1) != 0
                : original.call(state, direction);
    }
}
