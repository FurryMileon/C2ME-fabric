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

package com.ishland.c2me.opts.worldgen.general.mixin.border;

import com.ishland.c2me.opts.worldgen.general.common.border.PerlinRim;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.util.math.noise.NoiseSampler;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.densityfunction.NoiseDensityFunction;
import net.minecraft.world.gen.sampler.SampleBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = NoiseDensityFunction.UnshiftedSampler.class, priority = 1000)
public abstract class MixinUnshiftedSampler {
    // The RandomState's compiler shares this immutable sampler between chunks but
    // does not share it between seeds. Keep its table with it, not in a static map.
    @Unique private volatile PerlinRim c2me$rim;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void c2me$prepareRim(NoiseSampler noise, double xzScale, double yScale, CallbackInfo ci) {
        c2me$rim = PerlinRim.create(noise, xzScale, yScale);
    }

    @WrapWithCondition(method = "fill", at = @At(value = "INVOKE", ordinal = 0, target =
            "Lnet/minecraft/util/math/noise/NoiseSampler;fill(Lnet/minecraft/world/gen/sampler/SampleBuffer;Lnet/minecraft/util/math/noise/SamplingRegion;DDF)V"), require = 0, expect = 0)
    private boolean c2me$sampleRim(NoiseSampler noise, SampleBuffer output, SamplingRegion volume,
                                   double xzScale, double yScale, float amplitude) {
        PerlinRim rim = c2me$rim;
        return rim == null || rim.sampleCleared(noise, output, volume, xzScale, yScale, amplitude) < 0;
    }
}
