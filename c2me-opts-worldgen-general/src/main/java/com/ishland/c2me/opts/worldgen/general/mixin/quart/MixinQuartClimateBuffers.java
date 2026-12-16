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

package com.ishland.c2me.opts.worldgen.general.mixin.quart;

import com.ishland.c2me.opts.worldgen.general.common.quart.QuartPlaneBuffer;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.biome.source.MultiNoiseBiomeSource;
import net.minecraft.world.biome.source.util.MultiNoiseUtil;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.Sampler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = MultiNoiseBiomeSource.class, priority = 1000)
public abstract class MixinQuartClimateBuffers {
    @WrapOperation(method = "getBoundedBiomeSupplier", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/gen/sampler/SampleBuffer;withCount(I)Lnet/minecraft/world/gen/sampler/SampleBuffer;"),
            require = 0, allow = 6)
    private SampleBuffer c2me$allocateQuartInput(int size, Operation<SampleBuffer> original,
                                                 @Local(argsOnly = true) MultiNoiseUtil.MultiNoiseSampler sampler,
                                                 @Local SamplingRegion volume,
                                                 @Share("quartClimateComponent") LocalIntRef component) {
        // The six allocations precede sampling and follow the climate target's component order.
        if (!QuartPlaneBuffer.PLAIN || sampler == null) return original.call(size);
        int ordinal = component.get();
        component.set(ordinal + 1);
        Sampler.Contextual input = switch (ordinal) {
            case 0 -> sampler.temperature();
            case 1 -> sampler.humidity();
            case 2 -> sampler.continentalness();
            case 3 -> sampler.erosion();
            case 4 -> sampler.depth();
            default -> sampler.weirdness();
        };
        if (input == null) return original.call(size);
        SampleBuffer plane = QuartPlaneBuffer.tryCreate(input.sampler(), volume);
        return plane != null ? plane : original.call(size);
    }
}
