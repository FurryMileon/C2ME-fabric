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

package com.ishland.c2me.opts.natives_math.mixin;

import com.ishland.c2me.base.common.theinterface.INativePerlinSampler;
import com.ishland.c2me.base.common.util.NoisePacking;
import com.ishland.c2me.opts.natives_math.common.Bindings;
import com.ishland.c2me.opts.natives_math.common.PerlinStack;
import com.ishland.c2me.opts.natives_math.common.ducks.LatticedNoiseSamplerExtension;
import net.minecraft.util.math.noise.LatticedNoiseSampler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.lang.foreign.MemorySegment;

@Mixin(LatticedNoiseSampler.class)
public class MixinLatticedNoiseSampler implements LatticedNoiseSamplerExtension, INativePerlinSampler {

    @Shadow
    @Final
    protected byte[] permutation;

    @Unique
    private MemorySegment c2me$fusedPermutationTable;

    @Override
    public Stack c2me$allocateStack(int layers) {
        return PerlinStack.allocate(layers);
    }

    @Override
    public MemorySegment c2me$getFusedPermutationTableForNative() {
        MemorySegment table = this.c2me$fusedPermutationTable;
        if (table == null) {
            table = this.c2me$fusedPermutationTable = MemorySegment.ofArray(NoisePacking.buildFusedPermutationTable(this.permutation));
        }
        return table;
    }

    @Override
    public void c2me$addNativePerlinArea(double originX, double originY, double originZ, MemorySegment output,
                                        int sizeX, int sizeY, int sizeZ,
                                        int minBlockX, int minBlockY, int minBlockZ,
                                        int stepBlockX, int stepBlockY, int stepBlockZ,
                                        double scaleXz, double scaleY, float outputScale, boolean legacy, double smear) {
        MemorySegment table = this.c2me$getFusedPermutationTableForNative();
        if (legacy) {
            Bindings.c2me_natives_noise_perlin_sample_legacy_area(table, originX, originY, originZ, smear, output,
                    sizeX, sizeY, sizeZ, minBlockX, minBlockY, minBlockZ, stepBlockX, stepBlockY, stepBlockZ,
                    scaleXz, scaleY, outputScale);
        } else {
            Bindings.c2me_natives_noise_perlin_sample_base_area(table, originX, originY, originZ, output,
                    sizeX, sizeY, sizeZ, minBlockX, minBlockY, minBlockZ, stepBlockX, stepBlockY, stepBlockZ,
                    scaleXz, scaleY, outputScale);
        }
    }

    @Override
    public void c2me$addNativeShiftedPerlinArea(double originX, double originY, double originZ, MemorySegment output,
                                               int sizeX, int sizeY, int sizeZ,
                                               int minBlockX, int minBlockY, int minBlockZ,
                                               int stepBlockX, int stepBlockY, int stepBlockZ,
                                               double preScaleXz, double preScaleY,
                                               MemorySegment shiftX, MemorySegment shiftY, MemorySegment shiftZ,
                                               double scaleXz, double scaleY, float outputScale) {
        Bindings.c2me_natives_noise_perlin_sample_shifted_base_area(this.c2me$getFusedPermutationTableForNative(),
                originX, originY, originZ, output, sizeX, sizeY, sizeZ,
                minBlockX, minBlockY, minBlockZ, stepBlockX, stepBlockY, stepBlockZ,
                preScaleXz, preScaleY, shiftX, shiftY, shiftZ, scaleXz, scaleY, outputScale);
    }
}
