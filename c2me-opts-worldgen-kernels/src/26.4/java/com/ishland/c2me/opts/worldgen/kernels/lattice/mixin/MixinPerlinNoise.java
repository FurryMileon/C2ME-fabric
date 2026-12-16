// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.lattice.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.ishland.c2me.base.common.util.NoisePacking;
import com.ishland.c2me.opts.worldgen.kernels.lattice.NativeVolumes;
import com.ishland.c2me.opts.worldgen.kernels.lattice.PerlinLattice;
import com.ishland.c2me.opts.worldgen.kernels.lattice.SmearedVolumeAccess;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.synth.GradientNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import net.minecraft.world.level.levelgen.synth.SmearedPerlinNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PerlinNoise.class, remap = false)
public abstract class MixinPerlinNoise extends GradientNoise implements SmearedVolumeAccess {
    @Unique private short[] c2me$latticePairs;

    protected MixinPerlinNoise(RandomSource random) {
        super(random);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void c2me$packLatticePairs(CallbackInfo ci) {
        Class<?> type = this.getClass();
        if (type != PerlinNoise.class && type != SmearedPerlinNoise.class) return;
        this.c2me$latticePairs = NoisePacking.packPermutation512bShort(this.perms);
    }

    @WrapMethod(method = "sampleAndLerp")
    private float c2me$sampleLattice(int cellX, int cellY, int cellZ, float x, float y, float z, float fadeYInput,
                                     Operation<Float> original) {
        if (c2me$latticePairs == null) return original.call(cellX, cellY, cellZ, x, y, z, fadeYInput);
        return PerlinLattice.sample(c2me$latticePairs, cellX, cellY, cellZ, x, y, z, fadeYInput);
    }

    @WrapMethod(method = "addToVolume")
    private void c2me$volume(DensityBuffer output, DensityVolume volume, double scaleXz, double scaleY,
                             float amplitude, Operation<Void> original) {
        if (c2me$latticePairs == null || !PerlinLattice.supported(output, volume, scaleXz, scaleY)) {
            original.call(output, volume, scaleXz, scaleY, amplitude);
            return;
        }
        if (!NativeVolumes.add(this, output, volume, scaleXz, scaleY, offsetX, offsetY, offsetZ, amplitude, false, 0.0)) {
            this.c2me$addLatticeVolume(output, volume, scaleXz, scaleY, amplitude, false, 0.0);
        }
    }

    @Unique
    @Override
    public void c2me$addSmearedLatticeVolume(DensityBuffer output, DensityVolume volume, double scaleXz, double scaleY,
                                           float amplitude, double fudgeYScale) {
        if (NativeVolumes.add(this, output, volume, scaleXz, scaleY,
                offsetX, offsetY, offsetZ, amplitude, true, fudgeYScale)) return;
        // Wrapped fractional Y is in [0, 1); this positive scale cannot produce a nonzero smear.
        boolean smear = !(fudgeYScale >= 2.0 && Double.isFinite(fudgeYScale));
        this.c2me$addLatticeVolume(output, volume, scaleXz, scaleY, amplitude, smear, fudgeYScale);
    }

    @Unique
    private void c2me$addLatticeVolume(DensityBuffer output, DensityVolume volume, double scaleXz, double scaleY,
                                      float amplitude, boolean smear, double fudgeYScale) {
        PerlinLattice tile = PerlinLattice.scratch();
        float[] values = output.asArrayUnsafe();
        int sizeX = volume.sizeX();
        int sizeY = volume.sizeY();
        int sizeZ = volume.sizeZ();
        int strideX = volume.strideX();
        for (int yBase = 0; yBase < sizeY;) {
            int yCount = Math.min(tile.y.capacity(), sizeY - yBase);
            c2me$prepareAxis(tile.y, volume.blockY(yBase), volume.stepBlockY(), yCount, scaleY,
                    this.offsetY, smear, fudgeYScale);
            for (int xBase = 0; xBase < sizeX;) {
                int xCount = Math.min(tile.x.capacity(), sizeX - xBase);
                c2me$prepareAxis(tile.x, volume.blockX(xBase), volume.stepBlockX(), xCount, scaleXz,
                        this.offsetX, false, 0.0);
                for (int zBase = 0; zBase < sizeZ;) {
                    int zCount = Math.min(tile.z.capacity(), sizeZ - zBase);
                    c2me$prepareAxis(tile.z, volume.blockZ(zBase), volume.stepBlockZ(), zCount, scaleXz,
                            this.offsetZ, false, 0.0);
                    if (tile.addVisible(this.c2me$latticePairs, output, sizeX, sizeY, sizeZ, amplitude)) return;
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
            double position = wrap(input) + offset;
            int cell = Mth.floor(position);
            double fraction = position - cell;
            float fadeInput = (float) fraction;
            if (smear) {
                double clamped = input >= 0.0 && input < fraction ? input : fraction;
                fraction -= Mth.floor(clamped / fudgeYScale + (double) 1.0e-7f) * fudgeYScale;
            }
            axis.append(i, cell, (float) fraction, fadeInput);
        }
        axis.finish(count);
    }
}
