// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.lattice;

import com.ishland.c2me.opts.natives_math.common.Bindings;
import com.ishland.c2me.opts.natives_math.common.ducks.LatticedNoiseSamplerExtension;
import com.ishland.c2me.opts.natives_math.common.ducks.SampleBufferExtension;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;

/** One dispatch point: C2ME owns library selection, CPU dispatch and the Panama bindings. */
public final class NativeVolumes {
    private NativeVolumes() {}

    // The two extensions are installed by C2ME only if the user enabled native
    // math AND NativeLoader successfully loaded the library on this platform.
    public static boolean add(Object sampler, DensityBuffer out, DensityVolume v, double xz, double y,
                              double ox, double oy, double oz, float amplitude, boolean legacy, double smear) {
        // The upstream unshifted short-column loop transposes X/Z below four rows.
        if (!(sampler instanceof LatticedNoiseSamplerExtension source) || !(out instanceof SampleBufferExtension buffer)
                || v.sizeY() < 4 || (v.sizeY() < 8 && v.size() < 32) || out.size() != v.size()
                || !Float.isFinite(amplitude) || !validLayout(v)) return false;

        if (legacy && !sameSmear(v, y, oy, smear)) return false;
        var pairs = source.c2me$getFusedPermutationTableForNative();
        var destination = buffer.c2me$getHeapBackedMemorySegment();
        if (legacy) {
            Bindings.c2me_natives_noise_perlin_sample_legacy_area(pairs, ox, oy, oz, smear, destination,
                    v.sizeX(), v.sizeY(), v.sizeZ(), v.minBlockX(), v.minBlockY(), v.minBlockZ(),
                    v.stepBlockX(), v.stepBlockY(), v.stepBlockZ(), xz, y, amplitude);
        } else {
            Bindings.c2me_natives_noise_perlin_sample_base_area(pairs, ox, oy, oz, destination,
                    v.sizeX(), v.sizeY(), v.sizeZ(), v.minBlockX(), v.minBlockY(), v.minBlockZ(),
                    v.stepBlockX(), v.stepBlockY(), v.stepBlockZ(), xz, y, amplitude);
        }
        return true;
    }

    // The native epsilon is a double, the game's is a widened float. Test the
    // possible disagreement once per Y, before a single write to the destination.
    private static boolean sameSmear(DensityVolume v, double scale, double offset, double smear) {
        if (!(smear >= 0x1p-30 && Double.isFinite(smear))) return false;
        if (smear >= 2.0) return true;
        for (int i = 0; i < v.sizeY(); ++i) {
            double y = v.blockY(i) * scale;
            double py = (y - Math.floor(y * 0x1p-25 + 0.5) * 0x1p25) + offset;
            double f = py - Math.floor(py);
            double ratio = (y >= 0.0 && y < f ? y : f) / smear;
            if ((int) (ratio + 1e-7) != (int) (ratio + 1e-7f)) return false;
        }
        return true;
    }

    // The bindings receive raw heap segments and 32-bit coordinates. Validate
    // the actual product and the last index before calling either area kernel.
    public static boolean validLayout(DensityVolume v) {
        return v.sizeX() > 0 && v.sizeY() > 0 && v.sizeZ() > 0
                && (long) v.sizeX() * v.sizeY() <= Integer.MAX_VALUE / v.sizeZ()
                && axis(v.minBlockX(), v.stepBlockX(), v.sizeX())
                && axis(v.minBlockY(), v.stepBlockY(), v.sizeY())
                && axis(v.minBlockZ(), v.stepBlockZ(), v.sizeZ());
    }

    private static boolean axis(int origin, int step, int count) {
        long distance = (long) step * (count - 1);
        return step > 0 && distance <= Integer.MAX_VALUE && origin + distance <= Integer.MAX_VALUE;
    }
}
