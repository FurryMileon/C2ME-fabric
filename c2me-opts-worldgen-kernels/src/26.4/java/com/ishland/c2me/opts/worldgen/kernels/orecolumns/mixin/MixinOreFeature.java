// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.orecolumns.mixin;

import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = OreFeature.class, remap = false)
public abstract class MixinOreFeature {
    // size <= 64 gives 2 * (ceil(64 / 8) + ceil(64 / 16 + 0.5)) = 26.
    @Unique private static final int C2ME_MAX_ORE_GRID = 26;

    @Expression("new int[@(? * ?)]")
    @ModifyExpressionValue(method = "doPlace", at = @At(value = "MIXINEXTRAS:EXPRESSION", ordinal = 0), require = 1)
    private int c2me$addColumnMasks(int cells, @Local(argsOnly = true, index = 15) int xStart,
                                   @Local(argsOnly = true, index = 16) int zStart,
                                   @Local(argsOnly = true, index = 17) int width) {
        OreFeature feature = (OreFeature) (Object) this;
        if (feature.getClass() != OreFeature.class || feature.size() <= 0 || feature.size() > 64
                || width <= 0 || width > C2ME_MAX_ORE_GRID
                || xStart > Integer.MAX_VALUE - width || zStart > Integer.MAX_VALUE - width) {
            return cells;
        }
        // In the min array, append a Z mask per X row, then the X mask. The
        // max array still has exactly `cells` elements. The masks start at zero
        // in this invocation's array, including on reentry or after a failure.
        return cells + width + 1;
    }

    @WrapWithCondition(method = "doPlace", at = @At(value = "INVOKE", target = "Ljava/util/Arrays;fill([II)V"), require = 2, allow = 2)
    private boolean c2me$fillDenseColumns(int[] array, int value, @Local(name = "columnMinY") int[] low,
                                         @Local(name = "columnMaxY") int[] high) {
        return low.length == high.length;
    }

    // Initialize just the spans that make it past the radius and height tests.
    // The first use of index precedes both vanilla min/max operations.
    @ModifyVariable(method = "doPlace", at = @At(value = "LOAD", ordinal = 0), name = "index", require = 1, allow = 1)
    private int c2me$startColumn(int index, @Local(name = "columnMinY") int[] low,
                                @Local(name = "columnMaxY") int[] high,
                                @Local(name = "x") int x, @Local(name = "z") int z,
                                @Local(argsOnly = true, index = 15) int xStart,
                                @Local(argsOnly = true, index = 16) int zStart) {
        int cells = high.length;
        if (low.length != cells && c2me$touchOreColumn(low, cells, x - xStart, z - zStart)) {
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
    @ModifyVariable(method = "doPlace", at = @At(value = "LOAD", ordinal = 0), name = "gridX", require = 1)
    private int c2me$nextOreRow(int gridX, @Local(name = "columnMinY") int[] low,
                              @Local(name = "columnMaxY") int[] high) {
        return low.length == high.length ? gridX
                : Integer.numberOfTrailingZeros(low[low.length - 1] & (-1 << gridX));
    }

    @ModifyVariable(method = "doPlace", at = @At(value = "LOAD", ordinal = 0), name = "gridZ", require = 1)
    private int c2me$nextOreColumn(int gridZ, @Local(name = "gridX") int gridX,
                                 @Local(name = "columnMinY") int[] low,
                                 @Local(name = "columnMaxY") int[] high) {
        int cells = high.length;
        return low.length == cells ? gridZ
                : Integer.numberOfTrailingZeros(low[cells + gridX] & (-1 << gridZ));
    }
}
