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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.aquifer.column;

import com.ishland.c2me.opts.worldgen.vanilla.common.aquifer.column.ColumnAir;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.chunk.AquiferSampler;
import net.minecraft.world.gen.chunk.ChunkNoiseSampler;
import net.minecraft.world.gen.chunk.VerticalBlockSample;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = ChunkNoiseSampler.class, priority = 1000)
public abstract class MixinNoiseChunk {
    @WrapOperation(method = "<init>", require = 0, expect = 0, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/gen/chunk/ChunkNoiseSampler;findMaxY(Lnet/minecraft/util/math/noise/SamplingRegion;IILnet/minecraft/world/gen/sampler/PooledSampleBuffer;Lnet/minecraft/world/gen/chunk/AquiferSampler;)I"))
    private static int c2me$columnTop(SamplingRegion v, int x, int z, PooledSampleBuffer density,
                                      AquiferSampler aquifer, Operation<Integer> original) {
        if (aquifer.getClass() != AquiferSampler.Impl.class || !(aquifer instanceof ColumnAir bound)
                || bound.c2me$columnAirFromY() == Integer.MAX_VALUE) {
            return original.call(v, x, z, density, aquifer);
        }
        int y = v.sizeY() - 1;
        int index = v.getIndex(x, y, z);
        int lower = Math.max(1, bound.c2me$columnAirFromY() - v.minBlockY());
        // Never skip the last probe, even in an empty column: it sets shouldScheduleFluidUpdate.
        // prepareColumn needs the flag at every Y, so it deliberately doesn't use this shortcut.
        while (y >= lower && density.get(index) <= 0.0F) {
            --index;
            --y;
        }
        int bx = v.translateX(x), bz = v.translateZ(z);
        for (; y >= 0; --y, --index) {
            if (aquifer.apply(bx, v.translateY(y), bz, density.get(index)) != VerticalBlockSample.AIR) return y;
        }
        return -1;
    }
}
