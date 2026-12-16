// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.lowdim;

import com.ishland.c2me.opts.worldgen.kernels.buffers.VolumeBuffers;
import net.minecraft.world.level.levelgen.densityfunction.CachingDensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.op.BinaryFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.LerpFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.SliceFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.UnaryFunction;

public final class TerrainPlanes {
    private TerrainPlanes() {
    }

    public static boolean fill(UnaryFunction.LeakyReLUSampler activation, SamplerContext context,
                               DensityBuffer output, DensityVolume volume) {
        // The scaled terrain arm of sloped_cheese: quarter_negative(((Y + offset) + jagged) * factor) * 4.
        if (activation.negativeFactor() != 0.25F
                || !(activation.input() instanceof BinaryFunction.MulSampler scale)
                || !(scale.left() instanceof BinaryFunction.AddSampler terrain)
                || !(terrain.left() instanceof BinaryFunction.AddSampler depth)
                || !(depth.left() instanceof SliceFunction.XzSampler strip)
                || !(depth.right() instanceof SliceFunction.YSampler offset)
                || !(terrain.right() instanceof SliceFunction.YSampler jagged)
                || !(scale.right() instanceof SliceFunction.YSampler factor)
                || offset.y() != jagged.y() || offset.y() != factor.y()) return false;

        int height = volume.sizeY();
        if (height == 1 || volume.size() == height || !VolumeBuffers.supported(context, output, volume.size())) return false;
        DensitySampler gradient = strip.input();
        if (!gradient.getClass().getName().equals(
                "net.minecraft.world.level.levelgen.densityfunction.generator.GradientFunction$ClampedSampler")
                || !(cachedPlaneInput(offset) instanceof LerpFunction.Sampler)
                || !(cachedPlaneInput(jagged) instanceof BinaryFunction.MulSampler)
                || !(cachedPlaneInput(factor) instanceof LerpFunction.ConstFirstSampler blend)
                || blend.first() != 10.0F) return false;

        // These are the exact volumes of the slice children, including steps on the fixed axes.
        DensityVolume column = new DensityVolume(1, height, 1, strip.x(), volume.minBlockY(), strip.z(),
                volume.stepBlockX(), volume.stepBlockY(), volume.stepBlockZ());
        DensityVolume plane = new DensityVolume(volume.sizeX(), 1, volume.sizeZ(),
                volume.minBlockX(), offset.y(), volume.minBlockZ(),
                volume.stepBlockX(), volume.stepBlockY(), volume.stepBlockZ());
        gradient.sampleVolume(context, output.slice(height), column);
        // Keep independent copies: later children may replace a previously sampled cache entry.
        try (ScopedDensityBuffer offsets = context.acquireBuffer(plane)) {
            offset.input().sampleVolume(context, offsets, plane);
            try (ScopedDensityBuffer jaggedness = context.acquireBuffer(plane)) {
                jagged.input().sampleVolume(context, jaggedness, plane);
                try (ScopedDensityBuffer factors = context.acquireBuffer(plane)) {
                    factor.input().sampleVolume(context, factors, plane);
                    combine(output.asArrayUnsafe(), offsets.asArrayUnsafe(), jaggedness.asArrayUnsafe(),
                            factors.asArrayUnsafe(), plane.size(), height);
                }
            }
        }
        return true;
    }

    private static DensitySampler cachedPlaneInput(SliceFunction.YSampler slice) {
        // Inspect the prepared cache, but still sample through it with its original plane key.
        if (slice.input() instanceof CachingDensitySampler cache
                && cache.input() instanceof SliceFunction.YSampler cachedSlice && cachedSlice.y() == slice.y()) {
            return cachedSlice.input();
        }
        return null;
    }

    private static void combine(float[] output, float[] offsets, float[] jaggedness, float[] factors,
                                int columns, int height) {
        // The first column holds the Y strip. Write it last so other columns can reuse it in place.
        for (int column = columns - 1; column >= 0; --column) {
            float offset = offsets[column];
            float jagged = jaggedness[column];
            float factor = factors[column];
            int base = column * height;
            for (int y = 0; y < height; ++y) {
                float density = ((output[y] + offset) + jagged) * factor;
                output[base + y] = (density > 0.0F ? density : density * 0.25F) * 4.0F;
            }
        }
    }
}
