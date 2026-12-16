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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.spring;

import com.ishland.c2me.opts.worldgen.vanilla.common.spring.SpringEligibility;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.feature.SpringFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SpringFeature.class, priority = 1000)
public abstract class MixinSpringFeature {
    // The roof, required floor, and origin checks have passed. Only reject here;
    // vanilla still decides and performs all writes and fluid tick scheduling.
    @Inject(method = "generate(Lnet/minecraft/world/StructureWorldAccess;Lnet/minecraft/world/gen/chunk/ChunkGenerator;Lnet/minecraft/util/math/random/Random;Lnet/minecraft/util/math/BlockPos;)Z",
            slice = @Slice(from = @At(value = "INVOKE", target = "Lnet/minecraft/block/BlockState;isAir()Z"),
                    to = @At(value = "INVOKE", target = "Lnet/minecraft/world/StructureWorldAccess;isAir(Lnet/minecraft/util/math/BlockPos;)Z", ordinal = 0)),
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/math/BlockPos;west()Lnet/minecraft/util/math/BlockPos;", ordinal = 0),
            cancellable = true, require = 0, allow = 1)
    private void c2me$vetoIneligibleSpring(StructureWorldAccess level, ChunkGenerator generator, Random random,
                                          BlockPos origin, CallbackInfoReturnable<Boolean> cir) {
        if (SpringEligibility.rejects((SpringFeature) (Object) this, level, origin)) cir.setReturnValue(false);
    }
}
