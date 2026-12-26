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

package com.ishland.c2me.opts.worldgen.vanilla.common.surface;

import net.minecraft.util.math.MathHelper;
import net.minecraft.world.gen.surfacebuilder.BooleanSupplier;
import net.minecraft.world.gen.surfacebuilder.MaterialRuleContext;

public final class ScalarSurfaceTests {
    private ScalarSurfaceTests() {
    }

    // Stone depth changes with the position, everything in the limit only with the column.
    // Nothing is called back during a test, so it needs no stamp, boxing or cached result.
    public record StoneDepth(MaterialRuleContext context, int offset, boolean addSurfaceDepth, int secondaryDepthRange,
                             boolean ceiling) implements BooleanSupplier {
        public int limit() {
            return 1 + offset + (addSurfaceDepth ? context.getRunDepth() : 0) + (secondaryDepthRange == 0 ? 0
                    : (int) MathHelper.map(context.getSecondaryDepth(), -1.0, 1.0, 0.0, secondaryDepthRange));
        }

        @Override public boolean get() {
            return (ceiling ? context.getStoneDepthBelow() : context.getStoneDepthAbove()) <= limit();
        }
    }

    /** Below the preliminary surface of a column this is false at every height. */
    public record AboveSurface(MaterialRuleContext context) implements BooleanSupplier {
        @Override public boolean get() {
            return context.getBlockY() >= context.estimateSurfaceHeight();
        }
    }

    // Outside the transition band no positional RNG is used and there is no
    // reason to update a LazyYCondition's stamp or its boxed cached result.
    public record VerticalBand(MaterialRuleContext context, int floor, int ceiling, BooleanSupplier transition)
            implements BooleanSupplier {
        @Override public boolean get() {
            int y = context.getBlockY();
            return y <= floor || (y < ceiling && transition.get());
        }
    }

    public static BooleanSupplier waterHeight(MaterialRuleContext context, int offset, boolean addStoneDepth) {
        if (addStoneDepth) {
            return () -> {
                int water = context.getFluidHeight();
                return water == Integer.MIN_VALUE || context.getBlockY() + context.getStoneDepthAbove() >= water + offset;
            };
        }
        return () -> {
            int water = context.getFluidHeight();
            return water == Integer.MIN_VALUE || context.getBlockY() >= water + offset;
        };
    }
}
