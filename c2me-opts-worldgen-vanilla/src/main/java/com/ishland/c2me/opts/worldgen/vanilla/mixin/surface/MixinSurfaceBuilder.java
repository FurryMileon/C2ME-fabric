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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.surface;

import com.ishland.c2me.opts.worldgen.vanilla.common.surface.RunDepthPlane;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.util.math.noise.NoiseSampler;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.math.random.RandomSplitter;
import net.minecraft.world.gen.surfacebuilder.SurfaceBuilder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SurfaceBuilder.class, priority = 1000)
public abstract class MixinSurfaceBuilder {
    @Shadow @Final private NoiseSampler surfaceNoise;
    @Unique private ThreadLocal<RunDepthPlane> c2me$depthPlane;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void c2me$prepareDepth(CallbackInfo ci) {
        this.c2me$depthPlane = RunDepthPlane.create(this.surfaceNoise);
    }

    // Keep the positional random draw and rounding in the game.
    @WrapOperation(method = "sampleRunDepth", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/util/math/noise/NoiseSampler;sample(DDD)F"), require = 0, expect = 0)
    private float c2me$sampleDepth(NoiseSampler source, double x, double y, double z, Operation<Float> original,
                                   @Share("plane") LocalRef<RunDepthPlane> planeRef) {
        ThreadLocal<RunDepthPlane> plane = this.c2me$depthPlane;
        if (plane == null || source != this.surfaceNoise || y != 0.0 || x != (int) x || z != (int) z
                || Thread.currentThread().isVirtual()) {
            return original.call(source, x, y, z);
        }
        RunDepthPlane local = plane.get();
        planeRef.set(local);
        return local.sample(source, (int) x, (int) z);
    }

    @WrapOperation(method = "sampleRunDepth", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/util/math/random/RandomSplitter;split(III)Lnet/minecraft/util/math/random/Random;"),
            require = 0, expect = 0)
    private Random c2me$split(RandomSplitter splitter, int x, int y, int z, Operation<Random> original,
                              @Share("plane") LocalRef<RunDepthPlane> planeRef) {
        RunDepthPlane plane = planeRef.get();
        Random random = plane == null ? null : plane.split(splitter, x, y, z);
        return random != null ? random : original.call(splitter, x, y, z);
    }
}
