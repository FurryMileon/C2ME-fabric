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

import com.ishland.c2me.opts.worldgen.vanilla.common.sculk.SpareOffsets;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.block.entity.SculkSpreadManager;
import net.minecraft.util.Util;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3i;
import net.minecraft.util.math.random.Random;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(SculkSpreadManager.Cursor.class)
public abstract class MixinCursorOffsets {

    @WrapOperation(method = "shuffleOffsets", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/util/Util;copyShuffled(Lit/unimi/dsi/fastutil/objects/ObjectArrayList;Lnet/minecraft/util/math/random/Random;)Ljava/util/List;"),
            require = 1)
    private static List<Vec3i> c2me$shuffleSpare(ObjectArrayList<Vec3i> offsets, Random random, Operation<List<Vec3i>> original) {
        SpareOffsets copy = SpareOffsets.copyOf(offsets);
        Util.shuffle(copy, random);
        return copy;
    }

    @WrapOperation(method = "getSpreadPos", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/block/entity/SculkSpreadManager$Cursor;shuffleOffsets(Lnet/minecraft/util/math/random/Random;)Ljava/util/List;"),
            require = 1)
    private static List<Vec3i> c2me$keepOffsets(Random random, Operation<List<Vec3i>> original,
                                               @Share("offsets") LocalRef<List<Vec3i>> taken) {
        List<Vec3i> offsets = original.call(random);
        taken.set(offsets);
        return offsets;
    }

    @ModifyReturnValue(method = "getSpreadPos", at = @At("RETURN"), require = 1)
    private static BlockPos c2me$releaseOffsets(BlockPos found, @Share("offsets") LocalRef<List<Vec3i>> taken) {
        if (taken.get() instanceof SpareOffsets spare) spare.release();
        return found;
    }

}
