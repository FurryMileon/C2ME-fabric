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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.structure;

import com.ishland.c2me.opts.worldgen.vanilla.common.structure.JigsawSpace;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.util.function.BooleanBiFunction;
import net.minecraft.util.shape.VoxelShape;
import org.apache.commons.lang3.mutable.MutableObject;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "net.minecraft.structure.pool.StructurePoolBasedGenerator$StructurePoolGenerator")
public class MixinStructurePoolGenerator {
    @Unique private JigsawSpace c2me$space;

    @WrapOperation(method = "generatePiece", require = 1, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/util/shape/VoxelShapes;matchesAnywhere(Lnet/minecraft/util/shape/VoxelShape;Lnet/minecraft/util/shape/VoxelShape;Lnet/minecraft/util/function/BooleanBiFunction;)Z"))
    private boolean c2me$outside(VoxelShape initial, VoxelShape candidate, BooleanBiFunction onlySecond,
                                 Operation<Boolean> original, @Local(ordinal = 2) MutableObject<VoxelShape> owner) {
        return this.c2me$space != null && this.c2me$space.intersects(owner, candidate)
                || original.call(initial, candidate, onlySecond);
    }

    @WrapOperation(method = "generatePiece", require = 1, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/util/shape/VoxelShapes;combine(Lnet/minecraft/util/shape/VoxelShape;Lnet/minecraft/util/shape/VoxelShape;Lnet/minecraft/util/function/BooleanBiFunction;)Lnet/minecraft/util/shape/VoxelShape;"))
    private VoxelShape c2me$subtract(VoxelShape initial, VoxelShape piece, BooleanBiFunction onlyFirst,
                                      Operation<VoxelShape> original, @Local(ordinal = 2) MutableObject<VoxelShape> owner) {
        if (!JigsawSpace.PLAIN) return original.call(initial, piece, onlyFirst);
        if (this.c2me$space == null) this.c2me$space = new JigsawSpace();
        this.c2me$space.subtract(owner, piece);
        return initial;
    }
}
