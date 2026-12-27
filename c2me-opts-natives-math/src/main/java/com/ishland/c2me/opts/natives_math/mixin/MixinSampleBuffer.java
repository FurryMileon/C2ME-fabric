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

import com.ishland.c2me.base.common.theinterface.INativeSampleBuffer;
import com.ishland.c2me.opts.natives_math.common.Bindings;
import com.ishland.c2me.opts.natives_math.common.ducks.SampleBufferExtension;
import net.minecraft.world.gen.sampler.SampleBuffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.foreign.MemorySegment;

@Mixin(SampleBuffer.class)
public class MixinSampleBuffer implements SampleBufferExtension, INativeSampleBuffer {

    @Shadow
    @Final
    protected float[] elems;
    @Unique
    private MemorySegment c2me$heapBackedMemorySegment;

    @Inject(method = "<init>*", at = @At("RETURN"))
    private void onInit(CallbackInfo ci) {
        this.c2me$heapBackedMemorySegment = MemorySegment.ofArray(this.elems);
    }

    @Override
    public MemorySegment c2me$getHeapBackedMemorySegment() {
        MemorySegment segment = this.c2me$heapBackedMemorySegment;
        if (segment == null) {
            this.c2me$heapBackedMemorySegment = segment = MemorySegment.ofArray(this.elems);
        }
        return segment;
    }

    @Override
    public boolean c2me$upscale5x49x5(float[] input, float[] output) {
        return Bindings.upscale5x49x5(input, output);
    }

    @Override
    public boolean c2me$flatMinimum(float[] terrain, float[] gate, float[] output,
                                    float lo, float hi, float flat, float zero) {
        return Bindings.flatMinimum(terrain, gate, output, lo, hi, flat, zero);
    }

    @Override
    public boolean c2me$ridge5x49x5(float[] predicate, float[] width, float[] a, float[] b, float[] output,
                                     float lo, float hi, float flat, float factor) {
        return Bindings.ridge5x49x5(predicate, width, a, b, output, lo, hi, flat, factor);
    }

}
