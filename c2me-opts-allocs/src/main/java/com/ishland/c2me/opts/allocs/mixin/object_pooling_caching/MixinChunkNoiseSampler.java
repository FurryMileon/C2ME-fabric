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
import net.minecraft.world.gen.chunk.ChunkNoiseSampler;
import net.minecraft.world.gen.chunk.VerticalBlockSample;
import net.minecraft.world.gen.noise.NoiseConfig;
import net.minecraft.world.gen.sampler.SampleBufferPool;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Arrays;

@Mixin(ChunkNoiseSampler.class)
public class MixinChunkNoiseSampler {
    @Shadow @Final private VerticalBlockSample verticalBlockSample;

    @Redirect(method = "getColumnSample", at = @At(value = "INVOKE", target = "Ljava/util/Arrays;fill([Ljava/lang/Object;Ljava/lang/Object;)V"))
    private void clearPreviousColumn(Object[] blocks, Object air) {
        // Extension blocks also raise the old maximum. Everything above it is already air.
        Arrays.fill(blocks, 0, verticalBlockSample.getMaxSetIndex() + 1, air);
    }

    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/gen/noise/NoiseConfig;allocatePool()Lnet/minecraft/world/gen/sampler/SampleBufferPool;"))
    private SampleBufferPool redirectPoolAlloc(NoiseConfig instance) {
        return ObjectCachingUtils.borrowCachedOrNewSampleBufferPool();
    }

    @Redirect(method = "close", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/gen/noise/NoiseConfig;reclaimPool(Lnet/minecraft/world/gen/sampler/SampleBufferPool;)V"))
    private void redirectPoolRelease(NoiseConfig instance, SampleBufferPool pool) {
        ObjectCachingUtils.returnCachedSampleBufferPool(pool);
    }

}
