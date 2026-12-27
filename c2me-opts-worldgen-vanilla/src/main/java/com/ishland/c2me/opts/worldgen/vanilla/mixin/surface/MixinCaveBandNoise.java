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

import com.ishland.c2me.base.common.theinterface.INativeSampleBuffer;
import com.ishland.c2me.opts.worldgen.general.common.cave.PerlinLayers;
import com.ishland.c2me.opts.worldgen.vanilla.common.surface.SurfaceRuleProgram;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.util.math.noise.NoiseSampler;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.sampler.SampleBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** The material context's three-dimensional double supplier, shared by thresholds for the same noise. */
@Mixin(targets = "net.minecraft.world.gen.surfacebuilder.MaterialRuleContext$2")
public abstract class MixinCaveBandNoise {
    @Unique private NoiseSampler c2me$source;
    @Unique private SampleBuffer[] c2me$tiles;
    @Unique private SamplingRegion[] c2me$regions;

    @WrapOperation(method = "getAsDouble", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/util/math/noise/NoiseSampler;sample(DDD)F"), require = 0, expect = 0)
    private float c2me$sampleBand(NoiseSampler source, double x, double y, double z, Operation<Float> original) {
        if (source != c2me$source) {
            if (c2me$source != null || !INativeSampleBuffer.class.isAssignableFrom(SampleBuffer.class)
                    || !PerlinLayers.stock(source) || !(source instanceof PerlinLayers.Stack stack)
                    || stack.c2me$plainLayers() == null || !SurfaceRuleProgram.unmodified(getClass())) {
                return original.call(source, x, y, z);
            }
            c2me$tiles = new SampleBuffer[8];
            c2me$regions = new SamplingRegion[8];
            c2me$source = source;
        }
        // Columns advance along Z. Keep the last eight section heights of this strip,
        // so a cave spanning several sections still reuses the samples in the next column.
        int blockX = (int) x, blockY = (int) y, blockZ = (int) z;
        int slot = (blockY >> 4) & 7;
        SamplingRegion region = c2me$regions[slot];
        SampleBuffer tile = c2me$tiles[slot];
        if (region == null || region.minBlockX() != blockX || region.minBlockY() != (blockY & ~15)
                || region.minBlockZ() != (blockZ & ~7)) {
            if (tile == null) c2me$tiles[slot] = tile = SampleBuffer.withCount(128);
            c2me$regions[slot] = null;
            region = new SamplingRegion(1, 16, 8, blockX, blockY & ~15, blockZ & ~7);
            // Unit scales preserve sample()'s coordinate products and octave accumulation order.
            tile.fill(0.0f);
            source.fill(tile, region, 1.0, 1.0, 1.0f);
            c2me$regions[slot] = region;
        }
        return tile.get((blockZ & 7) * 16 + (blockY & 15));
    }
}
