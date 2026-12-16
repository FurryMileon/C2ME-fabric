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

package com.ishland.c2me.opts.allocs.mixin.ore;

import com.ishland.c2me.opts.allocs.common.ore.OreScratch;
import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.world.gen.feature.BaseOreFeature;
import net.minecraft.world.gen.feature.OreFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = OreFeature.class, priority = 1000)
public abstract class MixinOreFeature {
    @Unique private static final boolean c2me$ownsGeometryLocals = OreScratch.ownsGeometryLocals(OreFeature.class,
            "com.ishland.c2me.opts.allocs.mixin.ore.MixinOreFeature")
            && OreScratch.ownsGeometryLocals(BaseOreFeature.class, "");

    // MixinExtras can replace a newarray result but not the instruction itself.
    // Reduce the discarded allocation to length zero before substituting the leased array.
    @Expression("new double[@(? * ?)]")
    @ModifyExpressionValue(method = "generateVeinPart", at = @At("MIXINEXTRAS:EXPRESSION"), require = 1, allow = 1)
    private int c2me$leaseOreScratch(int words, @Local(argsOnly = true, index = 15) int xStart,
                                     @Local(argsOnly = true, index = 16) int zStart,
                                     @Local(argsOnly = true, index = 17) int width,
                                     @Share("oreScratch") LocalRef<OreScratch> lease) {
        if (!c2me$sparseOre(xStart, zStart, width) || Thread.currentThread().isVirtual()) return words;
        lease.set(OreScratch.borrow(words));
        return 0;
    }

    @Expression("new double[?]")
    @ModifyExpressionValue(method = "generateVeinPart", at = @At("MIXINEXTRAS:EXPRESSION"), require = 1, allow = 1)
    private static double[] c2me$useLeasedSpheres(double[] array, @Share("oreScratch") LocalRef<OreScratch> lease) {
        OreScratch scratch = lease.get();
        return scratch == null ? array : scratch.spheres();
    }

    @Expression("new int[@(? * ?)]")
    @ModifyExpressionValue(method = "generateVeinPart", at = @At(value = "MIXINEXTRAS:EXPRESSION", ordinal = 0), require = 1, allow = 1)
    private int c2me$sizeOreMins(int cells, @Local(argsOnly = true, index = 15) int xStart,
                                 @Local(argsOnly = true, index = 16) int zStart,
                                 @Local(argsOnly = true, index = 17) int width,
                                 @Share("oreScratch") LocalRef<OreScratch> lease) {
        if (lease.get() != null) return 0;
        return c2me$sparseOre(xStart, zStart, width) ? cells + width + 1 : cells;
    }

    @Expression("new int[@(? * ?)]")
    @ModifyExpressionValue(method = "generateVeinPart", at = @At(value = "MIXINEXTRAS:EXPRESSION", ordinal = 1), require = 1, allow = 1)
    private static int c2me$sizeOreMaxs(int cells, @Share("oreScratch") LocalRef<OreScratch> lease) {
        return lease.get() == null ? cells : 0;
    }

    @Expression("new int[?]")
    @ModifyExpressionValue(method = "generateVeinPart", at = @At(value = "MIXINEXTRAS:EXPRESSION", ordinal = 0), require = 1, allow = 1)
    private static int[] c2me$useLeasedMins(int[] array, @Local(argsOnly = true, index = 17) int width,
                                          @Share("oreScratch") LocalRef<OreScratch> lease) {
        OreScratch scratch = lease.get();
        return scratch == null ? array : scratch.minY(width);
    }

    @Expression("new int[?]")
    @ModifyExpressionValue(method = "generateVeinPart", at = @At(value = "MIXINEXTRAS:EXPRESSION", ordinal = 1), require = 1, allow = 1)
    private static int[] c2me$useLeasedMaxs(int[] array, @Share("oreScratch") LocalRef<OreScratch> lease) {
        OreScratch scratch = lease.get();
        return scratch == null ? array : scratch.maxY();
    }

    @ModifyReturnValue(method = "generateVeinPart", at = @At("RETURN"), require = 1, allow = 1)
    private static boolean c2me$recycleOreScratch(boolean placed, @Share("oreScratch") LocalRef<OreScratch> lease) {
        OreScratch scratch = lease.get();
        if (scratch != null) scratch.release();
        return placed;
    }

    @Unique
    private boolean c2me$sparseOre(int xStart, int zStart, int width) {
        OreFeature feature = (OreFeature) (Object) this;
        return c2me$ownsGeometryLocals && feature.getClass() == OreFeature.class
                && feature.getSize() > 0 && feature.getSize() <= OreScratch.MAX_SIZE
                && width > 0 && width <= OreScratch.MAX_GRID
                && xStart <= Integer.MAX_VALUE - width && zStart <= Integer.MAX_VALUE - width;
    }

    @WrapWithCondition(method = "generateVeinPart", at = @At(value = "INVOKE", target = "Ljava/util/Arrays;fill([II)V"), require = 2, allow = 2)
    private boolean c2me$fillDenseColumns(int[] array, int value, @Local(index = 29) int[] low,
                                         @Local(index = 30) int[] high) {
        return !c2me$ownsGeometryLocals || low.length == high.length;
    }

    // Initialize just the spans that make it past the radius and height tests.
    // The first use of index precedes both vanilla min/max operations.
    @ModifyVariable(method = "generateVeinPart", at = @At(value = "LOAD", ordinal = 0), index = 65, require = 1, allow = 1)
    private int c2me$startColumn(int index, @Local(index = 29) int[] low,
                                @Local(index = 30) int[] high,
                                @Local(index = 50) int x, @Local(index = 56) int z,
                                @Local(argsOnly = true, index = 15) int xStart,
                                @Local(argsOnly = true, index = 16) int zStart) {
        int cells = high.length;
        if (c2me$ownsGeometryLocals && low.length != cells && c2me$touchOreColumn(low, cells, x - xStart, z - zStart)) {
            low[index] = Integer.MAX_VALUE;
            high[index] = Integer.MIN_VALUE;
        }
        return index;
    }

    @Unique
    private static boolean c2me$touchOreColumn(int[] low, int cells, int gridX, int gridZ) {
        int row = cells + gridX;
        int bit = 1 << gridZ;
        int mask = low[row];
        if ((mask & bit) != 0) return false;
        if (mask == 0) low[low.length - 1] |= 1 << gridX;
        low[row] = mask | bit;
        return true;
    }

    // The first load of each loop cursor is its bound check. Advance the
    // cursor there, retaining ascending X, then Z, then Y and the original
    // exit path. No matching bit gives 32, beyond any supported grid bound.
    @ModifyVariable(method = "generateVeinPart", at = @At(value = "LOAD", ordinal = 0), index = 39, require = 1)
    private int c2me$nextOreRow(int gridX, @Local(index = 29) int[] low,
                              @Local(index = 30) int[] high) {
        return !c2me$ownsGeometryLocals || low.length == high.length ? gridX
                : Integer.numberOfTrailingZeros(low[low.length - 1] & (-1 << gridX));
    }

    @ModifyVariable(method = "generateVeinPart", at = @At(value = "LOAD", ordinal = 0), index = 44, require = 1)
    private int c2me$nextOreColumn(int gridZ, @Local(index = 39) int gridX,
                                 @Local(index = 29) int[] low,
                                 @Local(index = 30) int[] high) {
        int cells = high.length;
        return !c2me$ownsGeometryLocals || low.length == cells ? gridZ
                : Integer.numberOfTrailingZeros(low[cells + gridX] & (-1 << gridZ));
    }
}
