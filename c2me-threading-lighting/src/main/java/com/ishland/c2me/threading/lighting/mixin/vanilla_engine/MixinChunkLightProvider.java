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

package com.ishland.c2me.threading.lighting.mixin.vanilla_engine;

import com.ishland.c2me.threading.lighting.LightPaths;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.chunk.light.ChunkLightProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ChunkLightProvider.class)
public abstract class MixinChunkLightProvider {

    @Shadow
    protected static boolean isTrivialForLighting(BlockState state) {
        throw new AssertionError();
    }

    @Shadow
    public static net.minecraft.util.shape.VoxelShape getOpaqueShape(BlockState state, Direction direction) {
        throw new AssertionError();
    }

    // Most steps are between blocks without occlusion shapes.
    @WrapMethod(method = "shapesCoverFullCube")
    private boolean c2me$shapesCoverFullCube(BlockState source, BlockState target, Direction direction,
                                             Operation<Boolean> original) {
        if (!LightPaths.SHAPES) return original.call(source, target, direction);
        if (isTrivialForLighting(source) && isTrivialForLighting(target)) return false;
        return VoxelShapes.unionCoversFullCube(getOpaqueShape(source, direction),
                getOpaqueShape(target, direction.getOpposite()));
    }
}
