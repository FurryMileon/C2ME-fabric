// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.waterline;

import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DfRewriteRule;
import net.minecraft.world.level.levelgen.densityfunction.generator.ConstantFunction;
import net.minecraft.world.level.levelgen.densityfunction.generator.GradientFunction;
import net.minecraft.world.level.levelgen.densityfunction.generator.NoiseFunction;
import net.minecraft.world.level.levelgen.densityfunction.generator.ShiftNoiseFunction;
import net.minecraft.world.level.levelgen.densityfunction.generator.SimpleDensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.BinaryFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.CacheFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.ClampFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.FindTopSurfaceFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.LerpFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.SplineFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.UnaryFunction;

import java.lang.ref.WeakReference;
import java.util.IdentityHashMap;

/** Reject arbitrary callbacks and coordinate transforms (e.g. slices at Y and Y+4096 alias the scalar cache). */
final class SurfaceGraph implements DfRewriteRule {
    // One immutable decision, not a registry of worlds. Races only repeat the traversal on a new config.
    private record Decision(WeakReference<Aquifer.Config> key, boolean supported) {}
    private static volatile Decision last;
    private final IdentityHashMap<DensityFunction, Boolean> visited = new IdentityHashMap<>();
    private boolean supported = true;

    static boolean supports(Aquifer.Config config) {
        Decision cached = last;
        if (cached != null && cached.key.refersTo(config)) return cached.supported;
        var graph = new SurfaceGraph();
        config.rewrite(graph);
        last = new Decision(new WeakReference<>(config), graph.supported);
        return graph.supported;
    }

    @Override public DensityFunction rewrite(DensityFunction node) {
        if (!supported || visited.put(node, Boolean.TRUE) != null) return node;
        var resolved = DfRewriteRule.INLINE_REFERENCE.rewrite(node);
        if (resolved != node) {
            rewrite(resolved);
        } else if (node instanceof ConstantFunction || node instanceof GradientFunction || node instanceof NoiseFunction
                || node instanceof ShiftNoiseFunction.ShiftA || node instanceof ShiftNoiseFunction.ShiftB
                || node == SimpleDensityFunction.BLEND_ALPHA || node == SimpleDensityFunction.BLEND_OFFSET
                || node instanceof BinaryFunction || node instanceof CacheFunction || node instanceof ClampFunction
                || node instanceof LerpFunction || node instanceof SplineFunction || node instanceof UnaryFunction
                || node instanceof FindTopSurfaceFunction) {
            node.rewriteChildren(this);
            // The context outlives the height pass. A slice in a later material rule
            // can address the same 12-bit Y key at a different vertical coordinate.
            if (supported && node instanceof CacheFunction && (node.domainAxes() & DensityFunction.AXIS_Y) != 0) {
                supported = false;
            }
            if (supported && node instanceof FindTopSurfaceFunction surface) {
                supported = surface.lowerBound() >= -2048 && surface.range().max() <= 2047;
            }
        } else {
            supported = false;
        }
        return node;
    }
}
