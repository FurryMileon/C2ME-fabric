// SPDX-License-Identifier: LGPL-3.0-only

package com.ishland.c2me.opts.worldgen.kernels.surface;

import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.condition.ConditionEvaluator;

public final class ScalarSurfaceTests {
    private ScalarSurfaceTests() {
    }

    // These inputs change only in updateY, which writes the fields without callbacks.
    // There is no callback during a test either, so another test at the same epoch
    // sees the same inputs; it does not need a stamp, boxing or a cached result.
    public static ConditionEvaluator stoneDepth(MaterialRuleContext context, int limit, boolean ceiling) {
        return ceiling ? () -> context.stoneDepthBelow() <= limit : () -> context.stoneDepthAbove() <= limit;
    }

    // Outside the transition band no positional RNG is used and there is no
    // reason to update a LazyYCondition's stamp or its boxed cached result.
    public record VerticalBand(MaterialRuleContext context, int floor, int ceiling, ConditionEvaluator transition)
            implements ConditionEvaluator {
        @Override public boolean test() {
            int y = context.blockY();
            return y <= floor || (y < ceiling && transition.test());
        }
    }

    public static ConditionEvaluator waterHeight(MaterialRuleContext context, int offset, boolean addStoneDepth) {
        if (addStoneDepth) {
            return () -> {
                int water = context.waterHeight();
                return water == Integer.MIN_VALUE || context.blockY() + context.stoneDepthAbove() >= water + offset;
            };
        }
        return () -> {
            int water = context.waterHeight();
            return water == Integer.MIN_VALUE || context.blockY() >= water + offset;
        };
    }
}
