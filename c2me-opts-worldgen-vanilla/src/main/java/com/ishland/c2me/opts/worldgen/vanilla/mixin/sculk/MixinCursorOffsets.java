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

import com.ishland.c2me.opts.worldgen.vanilla.common.sculk.WorldgenHooks;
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
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.ArrayDeque;
import java.util.List;

@Mixin(value = SculkSpreadManager.Cursor.class, priority = 1000)
public abstract class MixinCursorOffsets {
    @Shadow @Final private static ObjectArrayList<Vec3i> OFFSETS;

    // A search keeps its list until it returns: a callback during it may start another search. A search that
    // throws never returns its list, and the next one makes a new one.
    @Unique private static final ThreadLocal<ArrayDeque<ObjectArrayList<Vec3i>>> c2me$spare =
            ThreadLocal.withInitial(ArrayDeque::new);

    @WrapOperation(method = "getSpreadPos", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/block/entity/SculkSpreadManager$Cursor;shuffleOffsets(Lnet/minecraft/util/math/random/Random;)Ljava/util/List;"),
            require = 0, expect = 0)
    private static List<Vec3i> c2me$shuffleSpare(Random random, Operation<List<Vec3i>> original,
                                                @Share("offsets") LocalRef<ObjectArrayList<Vec3i>> taken) {
        if (!WorldgenHooks.PLAIN_SHUFFLE) return original.call(random);
        var copy = c2me$spare.get().pollLast();
        if (copy == null) copy = new ObjectArrayList<>();
        int size = OFFSETS.size();
        if (copy.size() != size) copy.size(size);
        for (int i = 0; i < size; i++) copy.set(i, OFFSETS.get(i));
        Util.shuffle(copy, random);
        taken.set(copy);
        return copy;
    }

    @ModifyReturnValue(method = "getSpreadPos", at = @At("RETURN"), require = 0, expect = 0)
    private static BlockPos c2me$returnSpare(BlockPos found, @Share("offsets") LocalRef<ObjectArrayList<Vec3i>> taken) {
        var copy = taken.get();
        if (copy != null) c2me$spare.get().addLast(copy);
        return found;
    }
}
