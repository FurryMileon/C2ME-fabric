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

import com.ishland.c2me.opts.worldgen.general.common.blend.BlendedEdges;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.util.math.noise.BlendedNoiseSampler;
import net.minecraft.world.gen.sampler.Sampler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = BlendedNoiseSampler.class, priority = 1000)
public abstract class MixinBlendFactory {
    @ModifyReturnValue(method = "createSampler(Lnet/minecraft/util/math/random/Random;)Lnet/minecraft/world/gen/sampler/Sampler;",
            at = @At("RETURN"), require = 0)
    private Sampler c2me$certifyBlend(Sampler result) {
        BlendedNoiseSampler settings = (BlendedNoiseSampler) (Object) this;
        if (result instanceof BlendedEdges edges && settings.xzScale() == 0.25 && settings.yScale() == 0.125
                && settings.xzFactor() == 80 && settings.yFactor() == 160 && settings.smearScaleMultiplier() == 8
                && BlendedEdges.stock()) edges.c2me$useBlendEdges();
        return result;
    }
}
