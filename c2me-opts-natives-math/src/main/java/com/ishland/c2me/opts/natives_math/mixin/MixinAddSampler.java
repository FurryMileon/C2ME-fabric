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

import com.ishland.c2me.base.common.theinterface.ITerrainMinimum;
import com.ishland.c2me.opts.natives_math.common.Bindings;
import com.ishland.c2me.opts.natives_math.common.BufferKernels;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.densityfunction.BinaryOperationDensityFunction;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.Sampler;
import net.minecraft.world.gen.sampler.SamplingContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = BinaryOperationDensityFunction.AddSampler.class, priority = 1000)
public abstract class MixinAddSampler {
    @Shadow @Final private Sampler left;
    @Shadow @Final private Sampler right;
    @Unique private static final boolean c2me$plain = BufferKernels.plain(BinaryOperationDensityFunction.AddSampler.class);

    @WrapMethod(method = "fill")
    private void c2me$combineNatively(SamplingContext context, SampleBuffer output, SamplingRegion volume,
                                       Operation<Void> original) {
        if (!c2me$plain || !BufferKernels.fits(output)) {
            original.call(context, output, volume);
            return;
        }
        boolean empty = this.left instanceof ITerrainMinimum && BufferKernels.emptyBeard(this.right, context);
        if (this.left instanceof ITerrainMinimum minimum && Bindings.TERRAIN_MINIMUM != null
                && minimum.c2me$fillMinimum(context, output, volume, empty, Bindings.TERRAIN_MINIMUM)) {
            if (empty) return; // The kernel already did the +0.0f, including negative zero inputs.
        } else {
            this.left.fill(context, output, volume);
        }
        try (PooledSampleBuffer other = context.allocateBufferFor(volume)) {
            this.right.fill(context, other, volume);
            int count = output.count();
            if (BufferKernels.vanilla(other) && other.count() >= count && other.getElems() != output.getElems()) {
                Bindings.bufferAdd(BufferKernels.segment(output), BufferKernels.segment(other), count);
            } else {
                for (int i = 0; i < count; i++) {
                    output.add(i, other.get(i));
                }
            }
        }
    }
}
