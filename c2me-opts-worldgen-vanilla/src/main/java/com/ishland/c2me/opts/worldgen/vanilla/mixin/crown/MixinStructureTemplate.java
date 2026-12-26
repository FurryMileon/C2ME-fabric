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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.crown;

import com.ishland.c2me.opts.worldgen.vanilla.common.crown.Crown;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.structure.StructureTemplate;
import net.minecraft.util.shape.VoxelSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = StructureTemplate.class, priority = 1000)
public abstract class MixinStructureTemplate {
    @WrapWithCondition(method = "updateCorner(Lnet/minecraft/world/WorldAccess;ILnet/minecraft/util/shape/VoxelSet;III)V",
            require = 0, expect = 0, allow = 1, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/util/shape/VoxelSet;forEachDirection(Lnet/minecraft/util/shape/VoxelSet$PositionConsumer;)V"))
    private static boolean c2me$emitTreeFaces(VoxelSet shape, VoxelSet.PositionConsumer consumer) {
        // Keep the template's actual neighbor callback, including reads, writes and RNG use.
        return !Crown.emitTreeFaces(shape, consumer);
    }
}
