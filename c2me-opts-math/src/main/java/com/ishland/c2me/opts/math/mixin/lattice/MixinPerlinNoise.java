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

package com.ishland.c2me.opts.math.mixin.lattice;

import com.ishland.c2me.base.common.util.NoisePacking;
import com.ishland.c2me.opts.math.common.lattice.NativeVolumes;
import com.ishland.c2me.opts.math.common.lattice.PerlinLattice;
import com.ishland.c2me.opts.math.common.lattice.SmearedVolumeAccess;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.noise.LatticedNoiseSampler;
import net.minecraft.util.math.noise.LegacyPerlinNoiseSampler;
import net.minecraft.util.math.noise.PerlinNoiseSampler;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.gen.sampler.SampleBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PerlinNoiseSampler.class, priority = 1000)
public abstract class MixinPerlinNoise extends LatticedNoiseSampler implements SmearedVolumeAccess {
    @Unique private short[] c2me$latticePairs;

    protected MixinPerlinNoise(Random random) {
        super(random);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void c2me$packLatticePairs(CallbackInfo ci) {
        Class<?> type = this.getClass();
        if (type != PerlinNoiseSampler.class && type != LegacyPerlinNoiseSampler.class) return;
        this.c2me$latticePairs = NoisePacking.packPermutation512bShort(this.permutation);
    }

    @WrapMethod(method = "sample(IIIFFFF)F")
    private float c2me$sampleLattice(int cellX, int cellY, int cellZ, float x, float y, float z, float fadeYInput,
                                     Operation<Float> original) {
        if (c2me$latticePairs == null) return original.call(cellX, cellY, cellZ, x, y, z, fadeYInput);
        return PerlinLattice.sample(c2me$latticePairs, cellX, cellY, cellZ, x, y, z, fadeYInput);
    }

    @WrapMethod(method = "fill")
    private void c2me$volume(SampleBuffer output, SamplingRegion volume, double scaleXz, double scaleY,
                             float amplitude, Operation<Void> original) {
        if (c2me$latticePairs == null || !PerlinLattice.supported(output, volume, scaleXz, scaleY)) {
            original.call(output, volume, scaleXz, scaleY, amplitude);
            return;
        }
        if (!NativeVolumes.add(this, output, volume, scaleXz, scaleY, originX, originY, originZ, amplitude, null, 0.0)) {
            this.c2me$addLatticeVolume(output, volume, scaleXz, scaleY, amplitude, false, 0.0);
        }
    }

    @Unique
    @Override
    public void c2me$addSmearedLatticeVolume(SampleBuffer output, SamplingRegion volume, double scaleXz, double scaleY,
                                           float amplitude, double fudgeYScale, NativeVolumes.SmearCheck check) {
        if (NativeVolumes.add(this, output, volume, scaleXz, scaleY,
                originX, originY, originZ, amplitude, check, fudgeYScale)) return;
        // Wrapped fractional Y is in [0, 1); this positive scale cannot produce a nonzero smear.
        boolean smear = !(fudgeYScale >= 2.0 && Double.isFinite(fudgeYScale));
        this.c2me$addLatticeVolume(output, volume, scaleXz, scaleY, amplitude, smear, fudgeYScale);
    }

    @Unique
    private void c2me$addLatticeVolume(SampleBuffer output, SamplingRegion volume, double scaleXz, double scaleY,
                                      float amplitude, boolean smear, double fudgeYScale) {
        PerlinLattice tile = PerlinLattice.scratch();
        float[] values = output.getElems();
        int sizeX = volume.sizeX();
        int sizeY = volume.sizeY();
        int sizeZ = volume.sizeZ();
        int strideX = volume.getStrideX();
        for (int yBase = 0; yBase < sizeY;) {
            int yCount = Math.min(tile.y.capacity(), sizeY - yBase);
            c2me$prepareAxis(tile.y, volume.translateY(yBase), volume.stepBlockY(), yCount, scaleY,
                    this.originY, smear, fudgeYScale);
            for (int xBase = 0; xBase < sizeX;) {
                int xCount = Math.min(tile.x.capacity(), sizeX - xBase);
                c2me$prepareAxis(tile.x, volume.translateX(xBase), volume.stepBlockX(), xCount, scaleXz,
                        this.originX, false, 0.0);
                for (int zBase = 0; zBase < sizeZ;) {
                    int zCount = Math.min(tile.z.capacity(), sizeZ - zBase);
                    c2me$prepareAxis(tile.z, volume.translateZ(zBase), volume.stepBlockZ(), zCount, scaleXz,
                            this.originZ, false, 0.0);
                    if (tile.addVisible(this.c2me$latticePairs, output, volume, amplitude)) return;
                    tile.addTile(this.c2me$latticePairs, values, xBase * strideX + zBase * sizeY + yBase,
                            strideX, sizeY, amplitude);
                    zBase += zCount;
                }
                xBase += xCount;
            }
            yBase += yCount;
        }
    }

    @Unique
    private static void c2me$prepareAxis(PerlinLattice.Axis axis, int block, int step, int count,
                                         double scale, double offset, boolean smear, double fudgeYScale) {
        axis.reset();
        for (int i = 0; i < count; ++i, block += step) {
            double input = (double) block * scale;
            double position = wrapCoord(input) + offset;
            int cell = MathHelper.floor(position);
            double fraction = position - cell;
            float fadeInput = (float) fraction;
            if (smear) {
                double clamped = input >= 0.0 && input < fraction ? input : fraction;
                fraction -= MathHelper.floor(clamped / fudgeYScale + (double) 1.0e-7f) * fudgeYScale;
            }
            axis.append(i, cell, (float) fraction, fadeInput);
        }
        axis.finish(count);
    }
}
