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

package com.ishland.c2me.opts.worldgen.vanilla.common.veins;

import com.ishland.c2me.opts.worldgen.general.common.cave.PerlinLayers;
import com.ishland.c2me.opts.worldgen.general.common.ridges.RidgeProgram;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.densityfunction.BinaryOperationDensityFunction;
import net.minecraft.world.gen.densityfunction.ClampDensityFunction;
import net.minecraft.world.gen.densityfunction.ConstantDensityFunction;
import net.minecraft.world.gen.densityfunction.GradientDensityFunction;
import net.minecraft.world.gen.densityfunction.NoiseDensityFunction;
import net.minecraft.world.gen.densityfunction.RangeChoiceDensityFunction;
import net.minecraft.world.gen.densityfunction.SliceDensityFunction;
import net.minecraft.world.gen.densityfunction.UnaryOperationDensityFunction;
import net.minecraft.world.gen.densityfunction.UpscaleDensityFunction;
import net.minecraft.world.gen.sampler.CachingSampler;
import net.minecraft.world.gen.sampler.Sampler;

/** Recognize the compiled expression, not a registry name. All other graphs retain their normal prefills. */
public final class VeinPattern {
    private VeinPattern() {}

    private static boolean y(Sampler value) {
        return value instanceof GradientDensityFunction.ClampToEdgeSampler g && g.axis() == Direction.Axis.Y && g.fromCoordinate() == -4064
                && g.minCoordinate() == -4064 && g.maxCoordinate() == 4062
                && g.fromValue() == -4064 && g.coordinateFactor() == 1;
    }

    private static boolean height(Sampler value) {
        return value instanceof SliceDensityFunction.SamplerXz slice && y(slice.input());
    }

    private static boolean constant(Sampler value, float expected) {
        return value instanceof ConstantDensityFunction.Sampler c && c.value() == expected;
    }

    private static boolean edge(Sampler value, float from, float to) {
        return value instanceof SliceDensityFunction.SamplerXz slice
                && slice.input() instanceof BinaryOperationDensityFunction.OffsetSampler offset && offset.right() == -0.2f
                && offset.left() instanceof BinaryOperationDensityFunction.ScaleSampler scale && scale.right() == 0.01f
                && scale.left() instanceof ClampDensityFunction.Sampler clamp && clamp.min() == 0 && clamp.max() == 20
                && clamp.input() instanceof BinaryOperationDensityFunction.Min min
                && min.left() instanceof BinaryOperationDensityFunction.InvertSampler upper && upper.left() == to && y(upper.right())
                && min.right() instanceof BinaryOperationDensityFunction.OffsetSampler lower && lower.right() == -from && y(lower.left());
    }

    static CachingSampler mask(RangeChoiceDensityFunction.VariableSampler outer) {
        boolean copper = outer.minInclusive() == 0 && outer.maxExclusive() == 50;
        if (!copper && !(outer.minInclusive() == -60 && outer.maxExclusive() == -8)) return null;
        if (!(height(outer.input()) && constant(outer.whenOutOfRange(), -1)
                && outer.whenInRange() instanceof RangeChoiceDensityFunction.VariableSampler enabled && enabled.minInclusive() == 0 && enabled.maxExclusive() == 1e6f
                && enabled.input() instanceof CachingSampler mask && mask.input() instanceof RangeChoiceDensityFunction.VariableSampler shape
                && shape.input() instanceof CachingSampler toggle && toggle.id() != mask.id()
                && constant(enabled.whenOutOfRange(), -1) && enabled.whenInRange() instanceof RangeChoiceDensityFunction.ConstantSampler test
                && test.minInclusive() == 0 && test.maxExclusive() == 1e6f
                && test.whenInRange() == 0.7f && test.whenOutOfRange() == -1
                && test.input() instanceof BinaryOperationDensityFunction.AddSampler sum
                && sum.left() instanceof BinaryOperationDensityFunction.OffsetSampler bias && bias.right() == -0.4f
                && edge(sum.right(), outer.minInclusive(), outer.maxExclusive()))) return null;
        if (copper ? bias.left() != toggle : !(bias.left() instanceof UnaryOperationDensityFunction.NegateSampler n && n.input() == toggle)) {
            return null;
        }
        return mask;
    }

    static boolean richness(Sampler sampler, CachingSampler toggle) {
        return sampler instanceof BinaryOperationDensityFunction.OffsetSampler add && add.right() == -0.3f
                && add.left() instanceof BinaryOperationDensityFunction.ScaleSampler scale && scale.right() == 1
                && scale.left() instanceof ClampDensityFunction.Sampler c && c.min() == 0.4f && c.max() == 0.6f
                && c.input() instanceof UnaryOperationDensityFunction.AbsSampler abs && abs.input() == toggle;
    }

    static VeinField build(CachingSampler mask, Sampler.Contextual root, SamplingRegion volume) {
        RangeChoiceDensityFunction.VariableSampler shape = (RangeChoiceDensityFunction.VariableSampler) mask.input();
        CachingSampler toggle = (CachingSampler) shape.input();
        if (shape.minInclusive() != -0.4f || shape.maxExclusive() != 0.4f || !constant(shape.whenInRange(), -1)
                || !(shape.whenOutOfRange() instanceof BinaryOperationDensityFunction.InvertSampler sub) || sub.left() != 0.08f
                || !(sub.right() instanceof BinaryOperationDensityFunction.Max max)
                || !(max.left() instanceof UnaryOperationDensityFunction.AbsSampler a) || !(max.right() instanceof UnaryOperationDensityFunction.AbsSampler b)) return null;
        NoiseDensityFunction.UnshiftedSampler t = source(toggle.input(), 0);
        NoiseDensityFunction.UnshiftedSampler x = source(a.input(), 1);
        NoiseDensityFunction.UnshiftedSampler z = source(b.input(), 1);
        if (t == null || x == null || z == null) return null;
        return new VeinField(mask, toggle, volume, root.context(), t, x, z);
    }

    // Only these uncached pointwise leaves are safe to sample over a shorter volume.
    private static NoiseDensityFunction.UnshiftedSampler source(Sampler sampler, float outside) {
        if (sampler instanceof UpscaleDensityFunction.GeneralSampler grid && RidgeProgram.linearCells(grid)
                && grid.input() instanceof RangeChoiceDensityFunction.VariableSampler range && height(range.input())
                && range.minInclusive() == -64 && range.maxExclusive() == 57 && constant(range.whenOutOfRange(), outside)
                && range.whenInRange() instanceof NoiseDensityFunction.UnshiftedSampler n && n.noise() instanceof PerlinLayers.Stack stack
                && stack.c2me$plainLayers() != null && Math.abs(n.xzScale()) <= 0x1p16 && Math.abs(n.yScale()) <= 0x1p16) return n;
        return null;
    }
}
