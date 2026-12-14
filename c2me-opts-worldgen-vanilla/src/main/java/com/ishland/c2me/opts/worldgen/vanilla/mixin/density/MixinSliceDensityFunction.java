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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.density;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.util.math.Direction;
import net.minecraft.world.gen.densityfunction.GradientDensityFunction;
import net.minecraft.world.gen.densityfunction.SliceDensityFunction;
import net.minecraft.world.gen.sampler.Sampler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SliceDensityFunction.class)
public class MixinSliceDensityFunction {
    @ModifyReturnValue(method = "compile", at = @At("RETURN"))
    private Sampler unwrapVerticalGradient(Sampler original) {
        // SLICE_UNIFORM_AXES inserts X/Z slices even for gradients that use only Y.
        if (original instanceof SliceDensityFunction.SamplerXz slice
                && slice.input() instanceof GradientDensityFunction.ClampToEdgeSampler gradient
                && gradient.axis() == Direction.Axis.Y) return gradient;
        return original;
    }
}
