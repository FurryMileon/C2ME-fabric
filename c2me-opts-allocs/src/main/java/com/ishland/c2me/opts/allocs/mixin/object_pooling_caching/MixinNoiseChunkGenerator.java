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

import com.ishland.c2me.base.mixin.access.IChunkNoiseSampler;
import com.ishland.c2me.opts.allocs.common.ObjectCachingUtils;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.BiomeView;
import net.minecraft.world.gen.chunk.ChunkNoiseSampler;
import net.minecraft.world.gen.chunk.NoiseChunkGenerator;
import net.minecraft.world.gen.noise.NoiseConfig;
import net.minecraft.world.gen.sampler.ContextualSamplerProvider;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.surfacebuilder.MaterialRule;
import net.minecraft.world.gen.surfacebuilder.SurfaceSampler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.ArrayList;
import java.util.Set;
import java.util.function.IntFunction;

@Mixin(NoiseChunkGenerator.class)
public class MixinNoiseChunkGenerator {

    @WrapOperation(method = "buildTerrainSync", at = @At(value = "NEW", target = "net/minecraft/world/gen/surfacebuilder/SurfaceSampler"))
    private SurfaceSampler borrowSurfaceBuffers(NoiseConfig noise, ContextualSamplerProvider samplers, SamplingRegion region,
                                                MaterialRule rule, BiomeView biomes, Set<?> possibleBiomes, Operation<SurfaceSampler> original,
                                                @Local ChunkNoiseSampler sampler, @Share("surface") LocalRef<ArrayList<PooledSampleBuffer>> lease) {
        var source = (IChunkNoiseSampler) sampler;
        var pool = source.getPool();
        var buffers = new ArrayList<PooledSampleBuffer>(4);
        lease.set(buffers);
        Thread owner = Thread.currentThread();
        IntFunction<SampleBuffer> allocator = size -> {
            if (Thread.currentThread() != owner || buffers.size() >= 4 || size > 16 * 384 * 16) return null;
            PooledSampleBuffer buffer = pool.allocate(size);
            buffers.add(buffer);
            buffer.fill(0.0F);
            return buffer;
        };
        return ScopedValue.where(ObjectCachingUtils.POOLED_SAMPLE_BUFFER_ALLOCATOR, allocator)
                .where(ObjectCachingUtils.SURFACE_SAMPLING_CONTEXT, source.getSamplingContext())
                .call(() -> original.call(noise, samplers, region, rule, biomes, possibleBiomes));
    }

    // Compiled rules still read these volumes during fillChunk. Vanilla closes the sampler on both exits.
    @WrapOperation(method = "buildTerrainSync", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/gen/chunk/ChunkNoiseSampler;close()V"), require = 2)
    private void releaseSurfaceBuffers(ChunkNoiseSampler sampler, Operation<Void> original,
                                       @Share("surface") LocalRef<ArrayList<PooledSampleBuffer>> lease) {
        try {
            var buffers = lease.get();
            if (buffers != null) {
                for (int i = 0; i < buffers.size(); i++) buffers.get(i).close();
            }
        } finally {
            original.call(sampler);
        }
    }
}
