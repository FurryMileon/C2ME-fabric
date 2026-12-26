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

package com.ishland.c2me.opts.worldgen.general.mixin.shape;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.common.shape.VoxelJoin;
import net.minecraft.util.function.BooleanBiFunction;
import net.minecraft.util.shape.BitSetVoxelSet;
import net.minecraft.util.shape.PairList;
import net.minecraft.util.shape.VoxelSet;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.BitSet;

@Mixin(BitSetVoxelSet.class)
public class MixinBitSetVoxelSet {
    @Shadow @Final private BitSet storage;
    @Shadow private int minX;
    @Shadow private int minY;
    @Shadow private int minZ;
    @Shadow private int maxX;
    @Shadow private int maxY;
    @Shadow private int maxZ;

    @Unique private static volatile Boolean c2me$plain;

    @Inject(method = "combine", at = @At("HEAD"), cancellable = true)
    private static void c2me$combineByRows(VoxelSet first, VoxelSet second, PairList xPoints, PairList yPoints,
                                           PairList zPoints, BooleanBiFunction function,
                                           CallbackInfoReturnable<BitSetVoxelSet> cir) {
        Boolean plain = c2me$plain;
        if (plain == null) c2me$plain = plain = WorldgenMixins.unmodified(BitSetVoxelSet.class, "combine", "getIndex",
                "inBoundsAndContains", "contains");
        if (!plain || xPoints.size() < 2 || yPoints.size() < 2 || zPoints.size() < 2) return;
        final BitSetVoxelSet shape = new BitSetVoxelSet(xPoints.size() - 1, yPoints.size() - 1, zPoints.size() - 1);
        final MixinBitSetVoxelSet out = (MixinBitSetVoxelSet) (Object) shape;
        final int[] bounds = VoxelJoin.combine(out.storage, first, second, xPoints, yPoints, zPoints, function);
        out.minX = bounds[0];
        out.minY = bounds[1];
        out.minZ = bounds[2];
        out.maxX = bounds[3] + 1;
        out.maxY = bounds[4] + 1;
        out.maxZ = bounds[5] + 1;
        cir.setReturnValue(shape);
    }
}
