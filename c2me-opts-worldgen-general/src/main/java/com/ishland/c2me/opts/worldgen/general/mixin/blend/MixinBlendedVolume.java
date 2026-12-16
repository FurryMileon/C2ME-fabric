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

package com.ishland.c2me.opts.worldgen.general.mixin.blend;

import com.ishland.c2me.base.common.density.VolumeBuffers;
import com.ishland.c2me.opts.worldgen.general.common.blend.BlendedEdges;
import com.ishland.c2me.opts.worldgen.general.common.border.VolumeRim;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.SharedConstants;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.densityfunction.LerpDensityFunction;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.SamplingContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = LerpDensityFunction.SamplerVV.class, priority = 1000)
public abstract class MixinBlendedVolume implements BlendedEdges {
    @Unique private volatile VolumeRim c2me$blendRim;

    @Override public void c2me$useBlendEdges() {
        c2me$blendRim = new VolumeRim();
    }

    @WrapMethod(method = "fill", require = 0)
    private void c2me$sampleBlend(SamplingContext context, SampleBuffer dst, SamplingRegion v, Operation<Void> original) {
        // A masked operand may contain holes. Only the result after the lerp is a complete field.
        VolumeRim rim = c2me$blendRim;
        if (rim != null && !SharedConstants.DEBUG_ENABLE_FARLANDS && VolumeBuffers.supported(context, dst, v.getVolume())
                && rim.sample(context, dst, v, (ctx, out, region, clipped) -> original.call(ctx, out, region)) >= 0) return;
        original.call(context, dst, v);
    }
}
