// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.shiftbatch;

import com.ishland.c2me.opts.worldgen.kernels.cave.PerlinLayers;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;
import net.minecraft.world.level.levelgen.synth.Noise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;

public final class ShiftedNoiseBatch {
    private ShiftedNoiseBatch() {
    }

    // output still holds shift X. A null shiftY means the XZ sampler (no Y addition).
    public static boolean trySample(SamplerContext context, Noise noise, DensityBuffer output, DensityBuffer shiftY,
                                    DensityBuffer shiftZ, DensityVolume volume, double xzScale, double yScale) {
        if (!(noise instanceof PerlinLayers.Stack stack)
                || !Double.isFinite(xzScale) || !Double.isFinite(yScale)) return false;
        PerlinLayers layers = stack.c2me$plainLayers();
        if (layers == null || layers.size() == 0) return false;
        int size = volume.size();
        if (!vanillaBuffer(output, size) || !vanillaBuffer(shiftZ, size)
                || (shiftY != null && !vanillaBuffer(shiftY, size))) return false;

        if (NativeShifts.apply(context, layers, volume, output, shiftY, shiftZ, xzScale, yScale)) return true;
        if (volume.sizeZ() < 2 || layers.size() < 2) return false;
        sampleStrips(noise, layers, output.asArrayUnsafe(), shiftY == null ? null : shiftY.asArrayUnsafe(),
                shiftZ.asArrayUnsafe(), volume, xzScale, yScale);
        return true;
    }

    private static boolean vanillaBuffer(DensityBuffer buffer, int size) {
        if (buffer == null) return false;
        Class<?> type = buffer.getClass();
        return (type == DensityBuffer.class || type == ScopedDensityBuffer.class) && buffer.size() == size;
    }

    private static void sampleStrips(Noise stack, PerlinLayers layers, float[] output, float[] shiftY, float[] shiftZ,
                                     DensityVolume volume, double xzScale, double yScale) {
        int sizeY = volume.sizeY();
        int sizeZ = volume.sizeZ();
        int index = 0;
        for (int x = 0; x < volume.sizeX(); ++x) {
            double baseX = volume.blockX(x) * xzScale;
            int z = 0;
            for (; z + 1 < sizeZ; z += 2) {
                double baseZ0 = volume.blockZ(z) * xzScale;
                double baseZ1 = volume.blockZ(z + 1) * xzScale;
                for (int y = 0; y < sizeY; ++y, ++index) {
                    double baseY = volume.blockY(y) * yScale;
                    samplePair(layers, output, shiftY, shiftZ, index, index + sizeY, baseX, baseY, baseZ0, baseZ1);
                }
                index += sizeY;
            }
            // One unpaired column needs no batching.
            if (z < sizeZ) {
                double baseZ = volume.blockZ(z) * xzScale;
                for (int y = 0; y < sizeY; ++y, ++index) {
                    double baseY = volume.blockY(y) * yScale;
                    output[index] = stack.get(baseX + output[index], shiftY == null ? baseY : baseY + shiftY[index],
                            baseZ + shiftZ[index]);
                }
            }
        }
    }

    private static void samplePair(PerlinLayers layers, float[] output, float[] shiftY, float[] shiftZ, int i0, int i1,
                                   double baseX, double baseY, double baseZ0, double baseZ1) {
        double x0 = baseX + output[i0];
        double x1 = baseX + output[i1];
        double y0 = shiftY == null ? baseY : baseY + shiftY[i0];
        double y1 = shiftY == null ? baseY : baseY + shiftY[i1];
        double z0 = baseZ0 + shiftZ[i0];
        double z1 = baseZ1 + shiftZ[i1];
        float sum0 = 0.0f;
        float sum1 = 0.0f;
        // Keep the original frequency multiplication and left-to-right float sum on each lane.
        for (int i = 0; i < layers.size(); ++i) {
            PerlinLayers.Layer layer = layers.get(i);
            PerlinNoise octave = (PerlinNoise) layer.noise();
            double frequency = layer.frequency();
            float amplitude = layer.amplitude();
            double layerY0 = y0 * frequency;
            sum0 += amplitude * octave.get(x0 * frequency, layerY0, z0 * frequency);
            sum1 += amplitude * octave.get(x1 * frequency, shiftY == null ? layerY0 : y1 * frequency, z1 * frequency);
        }
        output[i0] = sum0;
        output[i1] = sum1;
    }
}
