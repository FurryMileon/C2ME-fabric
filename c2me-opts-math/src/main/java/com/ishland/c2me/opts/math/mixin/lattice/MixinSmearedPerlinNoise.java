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

import com.ishland.c2me.opts.math.common.lattice.NativeVolumes;
import com.ishland.c2me.opts.math.common.lattice.PerlinLattice;
import com.ishland.c2me.opts.math.common.lattice.SmearedVolumeAccess;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.util.math.noise.LegacyPerlinNoiseSampler;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.sampler.SampleBuffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = LegacyPerlinNoiseSampler.class, priority = 1000)
public abstract class MixinSmearedPerlinNoise {
    @Shadow @Final private double offsetScale;
    @Unique private final NativeVolumes.SmearCheck c2me$smearCheck = new NativeVolumes.SmearCheck();

    @WrapMethod(method = "fill", require = 1)
    private void c2me$addLatticeVolume(SampleBuffer output, SamplingRegion volume, double scaleXz, double scaleY,
                                       float amplitude, Operation<Void> original) {
        if (((Object) this).getClass() != LegacyPerlinNoiseSampler.class || !PerlinLattice.supported(output, volume, scaleXz, scaleY)) {
            original.call(output, volume, scaleXz, scaleY, amplitude);
            return;
        }
        ((SmearedVolumeAccess) this).c2me$addSmearedLatticeVolume(output, volume, scaleXz, scaleY, amplitude,
                this.offsetScale, c2me$smearCheck);
    }
}
