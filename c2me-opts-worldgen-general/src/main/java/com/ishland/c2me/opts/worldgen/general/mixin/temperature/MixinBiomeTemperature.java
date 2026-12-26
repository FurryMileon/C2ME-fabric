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

package com.ishland.c2me.opts.worldgen.general.mixin.temperature;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import it.unimi.dsi.fastutil.longs.Long2FloatLinkedOpenHashMap;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The temperature of a position costs less to compute than to look up: snow covering asks about a new
 * position every time, so each call missed a full 1024-entry map, inserted, and evicted the eldest.
 */
@Mixin(Biome.class)
public abstract class MixinBiomeTemperature {

    @Shadow
    private float computeTemperature(BlockPos pos, int seaLevel) {
        throw new AssertionError();
    }

    // A value that is not NaN is returned by vanilla as it is, so the map is never written.
    @WrapOperation(method = "getTemperature(Lnet/minecraft/util/math/BlockPos;I)F", at = @At(value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/longs/Long2FloatLinkedOpenHashMap;get(J)F"), require = 1)
    private float c2me$computeInstead(Long2FloatLinkedOpenHashMap cache, long packedPos, Operation<Float> original,
                                      @Local(argsOnly = true) BlockPos pos, @Local(argsOnly = true) int seaLevel) {
        return this.computeTemperature(pos, seaLevel);
    }

}
