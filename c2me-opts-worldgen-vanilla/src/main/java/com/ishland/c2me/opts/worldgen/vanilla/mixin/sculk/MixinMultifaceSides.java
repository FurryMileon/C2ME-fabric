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
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.block.BlockState;
import net.minecraft.block.MultifaceBlock;
import net.minecraft.state.property.Property;
import net.minecraft.util.math.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Vein growth and sculk cursors ask about faces constantly; each question looked the property up in the state. */
@Mixin(MultifaceBlock.class)
public abstract class MixinMultifaceSides {

    @WrapOperation(method = "hasDirection", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/block/BlockState;get(Lnet/minecraft/state/property/Property;Ljava/lang/Comparable;)Ljava/lang/Comparable;"),
            require = 1)
    private static Comparable<?> c2me$cachedSide(BlockState state, Property<?> property, Comparable<?> fallback,
                                                Operation<Comparable<?>> original, @Local(argsOnly = true) Direction direction) {
        return (((FaceSides) state).c2me$faceSides() >> direction.ordinal() & 1) != 0;
    }

}
