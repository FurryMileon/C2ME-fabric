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

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.vanilla.common.crown.Crown;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.structure.StructureTemplate;
import net.minecraft.util.math.AxisCycleDirection;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.BitSetVoxelSet;
import net.minecraft.util.shape.VoxelSet;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.WorldAccess;
import net.minecraft.world.gen.feature.TreeFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = TreeFeature.class, priority = 1000)
public abstract class MixinTreeFeature {
    // Only the face iteration inside updateCorner, called from this lambda, is replaced.
    @Unique private static final boolean c2me$plainCrown =
            WorldgenMixins.unmodified(TreeFeature.class, "method_35363")
            & WorldgenMixins.unmodified(StructureTemplate.class, "updateCorner")
            & WorldgenMixins.unmodified(BitSetVoxelSet.class, "forEachDirection", "contains", "getSize")
            & WorldgenMixins.unmodified(Direction.class, "from")
            & WorldgenMixins.unmodified(Direction.Axis.class, Direction.AxisDirection.class, AxisCycleDirection.class,
            AxisCycleDirection.NONE.getClass(), AxisCycleDirection.FORWARD.getClass(),
            AxisCycleDirection.BACKWARD.getClass());

    @WrapWithCondition(method = "method_35363", require = 0, expect = 0, allow = 1, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/structure/StructureTemplate;updateCorner(Lnet/minecraft/world/WorldAccess;ILnet/minecraft/util/shape/VoxelSet;III)V"))
    private static boolean c2me$scopeTreeEdges(WorldAccess level, int flags, VoxelSet shape,
                                               int x, int y, int z) {
        if (!c2me$plainCrown || level.getClass() != ChunkRegion.class || shape.getClass() != BitSetVoxelSet.class
                || !(shape instanceof BitSetShapeAccess access)) {
            return true;
        }
        return !Crown.updateTreeEdges(level, flags, shape, access.c2me$crownStorage(), x, y, z);
    }
}
