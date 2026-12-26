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

package com.ishland.c2me.opts.worldgen.general.common.shift;

import com.ishland.c2me.opts.worldgen.general.common.cave.PerlinLayers;
import net.minecraft.util.math.noise.NoiseSampler;
import net.minecraft.util.math.noise.PerlinNoiseSampler;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.SamplingContext;

public final class ShiftedNoiseBatch {
    private ShiftedNoiseBatch() {
    }

    // output still holds shift X. A null shiftY means the XZ sampler (no Y addition).
    public static boolean trySample(SamplingContext context, NoiseSampler noise, SampleBuffer output, SampleBuffer shiftY,
                                    SampleBuffer shiftZ, SamplingRegion volume, double xzScale, double yScale) {
        if (!(noise instanceof PerlinLayers.Stack stack)
                || !Double.isFinite(xzScale) || !Double.isFinite(yScale)) return false;
        PerlinLayers layers = stack.c2me$plainLayers();
        if (layers == null || layers.size() == 0) return false;
        int size = volume.getVolume();
        if (!vanillaBuffer(output, size) || !vanillaBuffer(shiftZ, size)
                || (shiftY != null && !vanillaBuffer(shiftY, size))) return false;

        if (NativeShifts.apply(context, layers, volume, output, shiftY, shiftZ, xzScale, yScale)) return true;
        if (volume.sizeZ() < 2 || layers.size() < 2) return false;
        sampleStrips(noise, layers, output.getElems(), shiftY == null ? null : shiftY.getElems(),
                shiftZ.getElems(), volume, xzScale, yScale);
        return true;
    }

    private static boolean vanillaBuffer(SampleBuffer buffer, int size) {
        if (buffer == null) return false;
        Class<?> type = buffer.getClass();
        return (type == SampleBuffer.class || type == PooledSampleBuffer.class) && buffer.count() == size;
    }

    private static void sampleStrips(NoiseSampler stack, PerlinLayers layers, float[] output, float[] shiftY, float[] shiftZ,
                                     SamplingRegion volume, double xzScale, double yScale) {
        int sizeY = volume.sizeY();
        int sizeZ = volume.sizeZ();
        int index = 0;
        for (int x = 0; x < volume.sizeX(); ++x) {
            double baseX = volume.translateX(x) * xzScale;
            int z = 0;
            for (; z + 1 < sizeZ; z += 2) {
                double baseZ0 = volume.translateZ(z) * xzScale;
                double baseZ1 = volume.translateZ(z + 1) * xzScale;
                for (int y = 0; y < sizeY; ++y, ++index) {
                    double baseY = volume.translateY(y) * yScale;
                    samplePair(layers, output, shiftY, shiftZ, index, index + sizeY, baseX, baseY, baseZ0, baseZ1);
                }
                index += sizeY;
            }
            // One unpaired column needs no batching.
            if (z < sizeZ) {
                double baseZ = volume.translateZ(z) * xzScale;
                for (int y = 0; y < sizeY; ++y, ++index) {
                    double baseY = volume.translateY(y) * yScale;
                    output[index] = stack.sample(baseX + output[index], shiftY == null ? baseY : baseY + shiftY[index],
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
            var layer = layers.get(i);
            PerlinNoiseSampler octave = (PerlinNoiseSampler) layer.noise();
            double frequency = layer.frequency();
            float amplitude = layer.amplitude();
            double layerY0 = y0 * frequency;
            sum0 += amplitude * octave.sample(x0 * frequency, layerY0, z0 * frequency);
            sum1 += amplitude * octave.sample(x1 * frequency, shiftY == null ? layerY0 : y1 * frequency, z1 * frequency);
        }
        output[i0] = sum0;
        output[i1] = sum1;
    }
}
