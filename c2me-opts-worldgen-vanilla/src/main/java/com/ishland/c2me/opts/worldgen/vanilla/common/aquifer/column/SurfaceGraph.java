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

package com.ishland.c2me.opts.worldgen.vanilla.common.aquifer.column;

import net.minecraft.util.math.Interval;
import net.minecraft.world.gen.chunk.AquiferSampler;
import net.minecraft.world.gen.densityfunction.BinaryOperationDensityFunction;
import net.minecraft.world.gen.densityfunction.BlendDensityFunction;
import net.minecraft.world.gen.densityfunction.CacheDensityFunction;
import net.minecraft.world.gen.densityfunction.ClampDensityFunction;
import net.minecraft.world.gen.densityfunction.ConstantDensityFunction;
import net.minecraft.world.gen.densityfunction.DensityFunction;
import net.minecraft.world.gen.densityfunction.DensityFunctionTypes;
import net.minecraft.world.gen.densityfunction.DensityFunctionVisitor;
import net.minecraft.world.gen.densityfunction.FindTopSurfaceDensityFunction;
import net.minecraft.world.gen.densityfunction.GradientDensityFunction;
import net.minecraft.world.gen.densityfunction.LerpDensityFunction;
import net.minecraft.world.gen.densityfunction.NoiseDensityFunction;
import net.minecraft.world.gen.densityfunction.OffsetDensityFunction;
import net.minecraft.world.gen.densityfunction.SplineDensityFunction;
import net.minecraft.world.gen.densityfunction.UnaryOperationDensityFunction;

import java.lang.ref.WeakReference;
import java.util.IdentityHashMap;

/** Reject arbitrary callbacks and coordinate transforms (e.g. slices at Y and Y+4096 alias the scalar cache). */
public final class SurfaceGraph implements DensityFunctionVisitor {
    // One immutable decision, not a registry of worlds. Races only repeat the traversal on a new config.
    private record Decision(WeakReference<AquiferSampler.Config> key, boolean supported, boolean shareable) {}
    private static volatile Decision last;
    private final IdentityHashMap<DensityFunction, Boolean> visited = new IdentityHashMap<>();
    private boolean supported = true;

    public static boolean supports(AquiferSampler.Config config) {
        return decide(config).supported;
    }

    /**
     * Whether the surface level of a column is the same wherever and however it is computed. Vanilla reads it
     * from a chunk's volume or samples the point, maybe from a volume something else cached under a domain warp.
     */
    public static boolean shares(AquiferSampler.Config config) {
        return decide(config).shareable;
    }

    private static Decision decide(AquiferSampler.Config config) {
        Decision cached = last;
        if (cached != null && cached.key.refersTo(config)) return cached;
        var graph = new SurfaceGraph();
        config.visit(graph);
        boolean shareable = graph.supported;
        if (shareable) {
            // Only surface levels are shared, and only the exclusion's sample is skipped by reordering.
            var agreement = new Agreement();
            agreement.visit(config.surfaceLevel());
            agreement.visit(config.exclusion());
            shareable = agreement.holds;
        }
        cached = new Decision(new WeakReference<>(config), graph.supported, shareable);
        last = cached;
        return cached;
    }

    @Override public DensityFunction visit(DensityFunction node) {
        if (!supported || visited.put(node, Boolean.TRUE) != null) return node;
        var resolved = DensityFunctionVisitor.INLINING.visit(node);
        if (resolved != node) {
            visit(resolved);
        } else if (node instanceof ConstantDensityFunction || node instanceof GradientDensityFunction || node instanceof NoiseDensityFunction
                || node instanceof OffsetDensityFunction.ShiftA || node instanceof OffsetDensityFunction.ShiftB
                || node == BlendDensityFunction.BLEND_ALPHA || node == BlendDensityFunction.BLEND_OFFSET
                || node instanceof BinaryOperationDensityFunction || node instanceof CacheDensityFunction || node instanceof ClampDensityFunction
                || node instanceof LerpDensityFunction || node instanceof SplineDensityFunction || node instanceof UnaryOperationDensityFunction
                || node instanceof FindTopSurfaceDensityFunction) {
            node.accept(this);
            // The context outlives the height pass. A slice in a later material rule
            // can address the same 12-bit Y key at a different vertical coordinate.
            if (supported && node instanceof CacheDensityFunction && (node.getVariantAxes() & DensityFunction.AXIS_Y) != 0) {
                supported = false;
            }
            if (supported && node instanceof FindTopSurfaceDensityFunction surface) {
                supported = surface.lowerBound() >= -2048 && surface.range().getMax() <= 2047;
            }
        } else {
            supported = false;
        }
        return node;
    }

    /**
     * Whether vanilla's point and volume sampling give the same values when nothing is blended. They differ
     * where a point sample skips an operand: a min or max whose other side passes its declared bound, which
     * rounding in gradients and splines can do, or a product or quotient with a non-finite value or, seen
     * through a division, a zero of the other sign. Unshifted noise may also round its coordinates differently.
     * The visit returns the node as it is without blending, so that its range is the range of those values.
     */
    private static final class Agreement implements DensityFunctionVisitor {
        private final IdentityHashMap<DensityFunction, DensityFunction> unblended = new IdentityHashMap<>();
        private boolean holds = true;

        @Override public DensityFunction visit(DensityFunction node) {
            DensityFunction result = unblended.get(node);
            if (result != null) return result;
            var resolved = DensityFunctionVisitor.INLINING.visit(node);
            if (resolved != node) {
                result = visit(resolved);
            } else if (node == BlendDensityFunction.BLEND_ALPHA) {
                result = DensityFunctionTypes.constant(1.0F);
            } else if (node == BlendDensityFunction.BLEND_OFFSET) {
                result = DensityFunctionTypes.zero();
            } else {
                result = node.accept(this);
                holds &= agrees(result) && (!(node instanceof BinaryOperationDensityFunction binary) || boundHolds(binary));
            }
            unblended.put(node, result);
            return result;
        }

        private static boolean agrees(DensityFunction node) {
            // Far from overflow, whatever rounding adds to a declared bound.
            Interval range = node.range();
            if (!(Math.abs(range.getMin()) <= 0x1p40F && Math.abs(range.getMax()) <= 0x1p40F)) return false;
            if (node instanceof BinaryOperationDensityFunction binary) {
                return binary.type() != BinaryOperationDensityFunction.Type.DIV || awayFromZero(binary.right().range());
            }
            if (node instanceof UnaryOperationDensityFunction unary) {
                return switch (unary.type()) {
                    case LOG, SQRT -> false;
                    case RECIPROCAL -> awayFromZero(unary.input().range());
                    default -> true;
                };
            }
            // A shifted noise samples point by point in both paths.
            if (node instanceof NoiseDensityFunction noise && noise.shiftX().equals(DensityFunctionTypes.zero())
                    && noise.shiftY().equals(DensityFunctionTypes.zero())
                    && noise.shiftZ().equals(DensityFunctionTypes.zero())) {
                return exactScale(noise.xzScale()) && exactScale(noise.yScale());
            }
            return true;
        }

        // A point sample of min(a, b) does not evaluate b where a is not above b's declared minimum, so that
        // minimum must be one which the values cannot pass: a constant which b is itself clamped to.
        private boolean boundHolds(BinaryOperationDensityFunction node) {
            boolean min = node.type() == BinaryOperationDensityFunction.Type.MIN;
            if (!min && node.type() != BinaryOperationDensityFunction.Type.MAX) return true;
            DensityFunction left = resolve(node.left()), right = resolve(node.right());
            if (left instanceof ConstantDensityFunction || right instanceof ConstantDensityFunction) return true;
            Interval range = visit(right).range();
            float bound = min ? range.getMin() : range.getMax();
            return right instanceof BinaryOperationDensityFunction clamp
                    && clamp.type() == (min ? BinaryOperationDensityFunction.Type.MAX : BinaryOperationDensityFunction.Type.MIN)
                    && (isConstant(clamp.left(), bound) || isConstant(clamp.right(), bound));
        }

        private static DensityFunction resolve(DensityFunction node) {
            DensityFunction resolved = DensityFunctionVisitor.INLINING.visit(node);
            return resolved == node ? node : resolve(resolved);
        }

        private static boolean isConstant(DensityFunction node, float value) {
            return resolve(node) instanceof ConstantDensityFunction constant && constant.value() == value;
        }

        // Scaling a frequency by a power of two is exact, so both paths round once, to the same value.
        private static boolean exactScale(double scale) {
            return scale == 0.0 || Math.abs(scale) == Math.scalb(1.0, Math.getExponent(scale));
        }

        // Too far from zero, next to its own size, for rounding to reach it.
        private static boolean awayFromZero(Interval range) {
            float nearest = Math.max(range.getMin(), -range.getMax());
            float farthest = Math.max(-range.getMin(), range.getMax());
            return nearest > farthest / 1024.0F;
        }
    }
}
