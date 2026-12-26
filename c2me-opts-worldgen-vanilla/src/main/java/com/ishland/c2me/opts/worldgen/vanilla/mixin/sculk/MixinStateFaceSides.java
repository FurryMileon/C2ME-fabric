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

import com.ishland.c2me.opts.worldgen.vanilla.common.sculk.FaceSides;
import net.minecraft.block.BlockState;
import net.minecraft.block.MultifaceBlock;
import net.minecraft.util.math.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = BlockState.class, priority = 1000)
public abstract class MixinStateFaceSides implements FaceSides {
    // Zero until computed; the seventh bit marks a computed value, so a racing reader sees one or the other.
    @Unique private int c2me$faces;

    @Override
    public int c2me$faceSides() {
        int faces = c2me$faces;
        if (faces == 0) {
            faces = 64;
            for (Direction direction : Direction.values()) {
                if (((BlockState) (Object) this).get(MultifaceBlock.getProperty(direction), false)) {
                    faces |= 1 << direction.ordinal();
                }
            }
            c2me$faces = faces;
        }
        return faces;
    }
}
