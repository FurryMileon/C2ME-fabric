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
import com.ishland.c2me.opts.worldgen.vanilla.common.structure.JigsawRotations;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.structure.StructurePlacementData;
import net.minecraft.structure.StructureTemplate;
import net.minecraft.structure.StructureTemplate.JigsawBlockInfo;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.BlockRotation;
import net.minecraft.util.shape.VoxelSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(value = StructureTemplate.class, priority = 1000)
public abstract class MixinStructureTemplate {
    @Unique private volatile JigsawRotations c2me$rotations;

    // Keep vanilla palette selection (including its random draw) and the caller's shuffle and stable sort.
    @Inject(method = "getJigsawInfos", cancellable = true, require = 0, expect = 0, at = @At(value = "INVOKE_ASSIGN",
            target = "Lnet/minecraft/structure/StructureTemplate$PalettedBlockInfoList;getOrCreateJigsawBlockInfos()Ljava/util/List;"))
    private void c2me$rotatedConnectors(BlockPos pos, BlockRotation rotation, CallbackInfoReturnable<List<JigsawBlockInfo>> cir,
                                        @Local StructurePlacementData placement, @Local List<JigsawBlockInfo> source) {
        if (pos != BlockPos.ORIGIN || (Object) getClass() != StructureTemplate.class || !JigsawRotations.PLAIN) return;
        JigsawRotations cache = this.c2me$rotations;
        if (cache == null) this.c2me$rotations = cache = new JigsawRotations();
        List<JigsawBlockInfo> rotated = cache.atOrigin(placement, source);
        if (rotated != null) cir.setReturnValue(rotated);
    }

    @WrapWithCondition(method = "updateCorner(Lnet/minecraft/world/WorldAccess;ILnet/minecraft/util/shape/VoxelSet;III)V",
            require = 0, expect = 0, allow = 1, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/util/shape/VoxelSet;forEachDirection(Lnet/minecraft/util/shape/VoxelSet$PositionConsumer;)V"))
    private static boolean c2me$emitTreeFaces(VoxelSet shape, VoxelSet.PositionConsumer consumer) {
        // Keep the template's actual neighbor callback, including reads, writes and RNG use.
        return !Crown.emitTreeFaces(shape, consumer);
    }
}
