// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.veins;

import com.ishland.c2me.opts.worldgen.kernels.cave.PerlinLayers;
import com.ishland.c2me.opts.worldgen.kernels.ridges.RidgeProgram;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.densityfunction.CachingDensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.generator.ConstantFunction;
import net.minecraft.world.level.levelgen.densityfunction.generator.NoiseFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.BinaryFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.ClampFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.SliceFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.UnaryFunction;

/** Recognize the compiled expression, not a registry name. All other graphs retain their normal prefills. */
public final class VeinPattern {
    private VeinPattern() {}

    public interface Range extends DensitySampler {
        DensitySampler input();
        float minInclusive();
        float maxExclusive();
        DensitySampler whenInRange();
        DensitySampler whenOutOfRange();
    }
    public interface Test extends DensitySampler {
        DensitySampler input();
        float minInclusive();
        float maxExclusive();
        float whenInRange();
        float whenOutOfRange();
    }
    public interface Gradient {
        Direction.Axis axis();
        int minCoordinate();
        int maxCoordinate();
        int fromCoordinate();
        float fromValue();
        float coordinateFactor();
    }

    private static boolean y(DensitySampler value) {
        return value instanceof Gradient g && g.axis() == Direction.Axis.Y && g.fromCoordinate() == -4064
                && g.minCoordinate() == -4064 && g.maxCoordinate() == 4062
                && g.fromValue() == -4064 && g.coordinateFactor() == 1;
    }

    private static boolean height(DensitySampler value) {
        return value instanceof SliceFunction.XzSampler slice && y(slice.input());
    }

    private static boolean constant(DensitySampler value, float expected) {
        return value instanceof ConstantFunction.Sampler c && c.value() == expected;
    }

    private static boolean edge(DensitySampler value, float from, float to) {
        return value instanceof SliceFunction.XzSampler slice
                && slice.input() instanceof BinaryFunction.ConstAddSampler offset && offset.right() == -0.2f
                && offset.left() instanceof BinaryFunction.ConstMulSampler scale && scale.right() == 0.01f
                && scale.left() instanceof ClampFunction.Sampler clamp && clamp.min() == 0 && clamp.max() == 20
                && clamp.input() instanceof BinaryFunction.MinSampler min
                && min.left() instanceof BinaryFunction.ConstSubSampler upper && upper.left() == to && y(upper.right())
                && min.right() instanceof BinaryFunction.ConstAddSampler lower && lower.right() == -from && y(lower.left());
    }

    static CachingDensitySampler mask(Range outer) {
        boolean copper = outer.minInclusive() == 0 && outer.maxExclusive() == 50;
        if (!copper && !(outer.minInclusive() == -60 && outer.maxExclusive() == -8)) return null;
        if (!(height(outer.input()) && constant(outer.whenOutOfRange(), -1)
                && outer.whenInRange() instanceof Range enabled && enabled.minInclusive() == 0 && enabled.maxExclusive() == 1e6f
                && enabled.input() instanceof CachingDensitySampler mask && mask.input() instanceof Range shape
                && shape.input() instanceof CachingDensitySampler toggle && toggle.id() != mask.id()
                && constant(enabled.whenOutOfRange(), -1) && enabled.whenInRange() instanceof Test test
                && test.minInclusive() == 0 && test.maxExclusive() == 1e6f
                && test.whenInRange() == 0.7f && test.whenOutOfRange() == -1
                && test.input() instanceof BinaryFunction.AddSampler sum
                && sum.left() instanceof BinaryFunction.ConstAddSampler bias && bias.right() == -0.4f
                && edge(sum.right(), outer.minInclusive(), outer.maxExclusive()))) return null;
        if (copper ? bias.left() != toggle : !(bias.left() instanceof UnaryFunction.NegateSampler n && n.input() == toggle)) {
            return null;
        }
        return mask;
    }

    static boolean richness(DensitySampler sampler, CachingDensitySampler toggle) {
        return sampler instanceof BinaryFunction.ConstAddSampler add && add.right() == -0.3f
                && add.left() instanceof BinaryFunction.ConstMulSampler scale && scale.right() == 1
                && scale.left() instanceof ClampFunction.Sampler c && c.min() == 0.4f && c.max() == 0.6f
                && c.input() instanceof UnaryFunction.AbsSampler abs && abs.input() == toggle;
    }

    static VeinField build(CachingDensitySampler mask, DensitySampler.Bound root, DensityVolume volume) {
        Range shape = (Range) mask.input();
        CachingDensitySampler toggle = (CachingDensitySampler) shape.input();
        if (shape.minInclusive() != -0.4f || shape.maxExclusive() != 0.4f || !constant(shape.whenInRange(), -1)
                || !(shape.whenOutOfRange() instanceof BinaryFunction.ConstSubSampler sub) || sub.left() != 0.08f
                || !(sub.right() instanceof BinaryFunction.MaxSampler max)
                || !(max.left() instanceof UnaryFunction.AbsSampler a) || !(max.right() instanceof UnaryFunction.AbsSampler b)) return null;
        NoiseFunction.Sampler t = source(toggle.input(), 0);
        NoiseFunction.Sampler x = source(a.input(), 1);
        NoiseFunction.Sampler z = source(b.input(), 1);
        if (t == null || x == null || z == null) return null;
        return new VeinField(mask, toggle, volume, root.context(), t, x, z);
    }

    // Only these uncached pointwise leaves are safe to sample over a shorter volume.
    private static NoiseFunction.Sampler source(DensitySampler sampler, float outside) {
        if (sampler instanceof RidgeProgram.Grid grid && grid.c2me$linearCells()
                && grid.input() instanceof Range range && height(range.input())
                && range.minInclusive() == -64 && range.maxExclusive() == 57 && constant(range.whenOutOfRange(), outside)
                && range.whenInRange() instanceof NoiseFunction.Sampler n && n.noise() instanceof PerlinLayers.Stack stack
                && stack.c2me$plainLayers() != null && Math.abs(n.xzScale()) <= 0x1p16 && Math.abs(n.yScale()) <= 0x1p16) return n;
        return null;
    }
}
