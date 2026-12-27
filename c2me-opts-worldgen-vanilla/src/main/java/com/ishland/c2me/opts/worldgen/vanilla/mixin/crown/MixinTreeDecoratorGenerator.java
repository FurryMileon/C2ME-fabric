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
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.gen.treedecorator.TreeDecorator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Comparator;

@Mixin(value = TreeDecorator.Generator.class, priority = 1000)
public abstract class MixinTreeDecoratorGenerator {
    @Unique private static final boolean c2me$plainOrder = WorldgenMixins.unmodified(TreeDecorator.Generator.class, "<init>")
            & WorldgenMixins.unmodified(BlockPos.class, "getY")
            & WorldgenMixins.unmodified(ObjectArrayList.class);

    // Logs, leaves and roots are all sorted by ascending Y. Tree decorators draw random numbers in
    // list order, so positions at the same height must keep their original set iteration order.
    @WrapWithCondition(method = "<init>", at = @At(value = "INVOKE", target =
            "Lit/unimi/dsi/fastutil/objects/ObjectArrayList;sort(Ljava/util/Comparator;)V"),
            require = 0, expect = 0, allow = 3)
    private boolean c2me$sortByLayer(ObjectArrayList<BlockPos> positions, Comparator<BlockPos> comparator) {
        if (!c2me$plainOrder || positions.getClass() != ObjectArrayList.class || positions.size() < 16) return true;
        int size = positions.size();
        Object[] elements = positions.elements();
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        for (int i = 0; i < size; i++) {
            if (!(elements[i] instanceof BlockPos pos) || pos.getClass() != BlockPos.class) return true;
            min = Math.min(min, pos.getY());
            max = Math.max(max, pos.getY());
        }
        if (min == max) return false;
        if ((long) max - min >= 64) return true;
        int[] offsets = new int[max - min + 1];
        for (int i = 0; i < size; i++) offsets[((BlockPos) elements[i]).getY() - min]++;
        int offset = 0;
        for (int i = 0; i < offsets.length; i++) {
            int count = offsets[i];
            offsets[i] = offset;
            offset += count;
        }
        Object[] sorted = new Object[size];
        for (int i = 0; i < size; i++) {
            BlockPos pos = (BlockPos) elements[i];
            sorted[offsets[pos.getY() - min]++] = pos;
        }
        System.arraycopy(sorted, 0, elements, 0, size);
        return false;
    }
}
