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

package com.ishland.c2me.opts.allocs.mixin.object_pooling_caching;

import com.ishland.c2me.opts.allocs.common.ObjectCachingUtils;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.Sampler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "net.minecraft.world.gen.surfacebuilder.MaterialRuleContext$DensityProvider")
public class MixinDensityProvider {

    @Shadow @Final private Sampler.Contextual sampler;

    @WrapOperation(method = "populate", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/gen/sampler/SampleBuffer;withCount(I)Lnet/minecraft/world/gen/sampler/SampleBuffer;"))
    private SampleBuffer borrow(int size, Operation<SampleBuffer> original) {
        // A custom rule can populate another context on this thread during construction.
        if (ObjectCachingUtils.SURFACE_SAMPLING_CONTEXT.isBound()
                && ObjectCachingUtils.SURFACE_SAMPLING_CONTEXT.get() == this.sampler.context()) {
            SampleBuffer buffer = ObjectCachingUtils.POOLED_SAMPLE_BUFFER_ALLOCATOR.get().apply(size);
            if (buffer != null) return buffer;
        }
        return original.call(size);
    }
}
