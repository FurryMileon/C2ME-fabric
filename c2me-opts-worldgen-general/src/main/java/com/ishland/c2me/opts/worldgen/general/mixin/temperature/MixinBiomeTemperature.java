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

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * The temperature of a position costs less to compute than to look up: snow covering asks about a new
 * position every time, so each call missed a full 1024-entry map, inserted, and evicted the eldest.
 */
@Mixin(value = Biome.class, priority = 1000)
public abstract class MixinBiomeTemperature {
    @Shadow private float computeTemperature(BlockPos pos, int seaLevel) {
        throw new AssertionError();
    }

    @Unique private static final boolean c2me$plainBiome = WorldgenMixins.unmodified(Biome.class, "getTemperature");

    @WrapMethod(method = "getTemperature(Lnet/minecraft/util/math/BlockPos;I)F", require = 0, expect = 0)
    private float c2me$compute(BlockPos pos, int seaLevel, Operation<Float> original) {
        return c2me$plainBiome ? computeTemperature(pos, seaLevel) : original.call(pos, seaLevel);
    }
}
