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

import net.minecraft.world.gen.chunk.AquiferSampler;
import net.minecraft.world.gen.densityfunction.BinaryOperationDensityFunction;
import net.minecraft.world.gen.densityfunction.BlendDensityFunction;
import net.minecraft.world.gen.densityfunction.CacheDensityFunction;
import net.minecraft.world.gen.densityfunction.ClampDensityFunction;
import net.minecraft.world.gen.densityfunction.ConstantDensityFunction;
import net.minecraft.world.gen.densityfunction.DensityFunction;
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
    private record Decision(WeakReference<AquiferSampler.Config> key, boolean supported) {}
    private static volatile Decision last;
    private final IdentityHashMap<DensityFunction, Boolean> visited = new IdentityHashMap<>();
    private boolean supported = true;

    public static boolean supports(AquiferSampler.Config config) {
        return decide(config).supported;
    }

    private static Decision decide(AquiferSampler.Config config) {
        Decision cached = last;
        if (cached != null && cached.key.refersTo(config)) return cached;
        var graph = new SurfaceGraph();
        config.visit(graph);
        cached = new Decision(new WeakReference<>(config), graph.supported);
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
}
