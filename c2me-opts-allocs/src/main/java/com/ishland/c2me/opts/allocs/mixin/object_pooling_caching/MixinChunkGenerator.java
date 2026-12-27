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

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.allocs.common.ObjectCachingUtils;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.structure.StructureStart;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.noise.NoiseConfig;
import net.minecraft.world.gen.sampler.SampleBufferPool;
import net.minecraft.world.gen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

@Mixin(ChunkGenerator.class)
public class MixinChunkGenerator {

    @Unique private static final boolean c2me$plainReferences =
            WorldgenMixins.unmodified(ChunkGenerator.class, "addStructureReferences")
            & WorldgenMixins.unmodified(ProtoChunk.class, "getStructureStarts");

    // The 17x17 reference pass only iterates each view once. Starts are complete before
    // this pass, so an empty map needs neither a live view nor the two wrapping iterators.
    @WrapOperation(method = "addStructureReferences", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/chunk/Chunk;getStructureStarts()Ljava/util/Map;"), require = 0, expect = 0)
    private Map<Structure, StructureStart> c2me$skipEmptyStarts(Chunk chunk, Operation<Map<Structure, StructureStart>> original) {
        if (c2me$plainReferences && chunk.getClass() == ProtoChunk.class && chunk instanceof StructureStartsAccess access) {
            var starts = access.c2me$structureStarts();
            if (starts.getClass() == HashMap.class && starts.isEmpty()) return Collections.emptyMap();
        }
        return original.call(chunk);
    }

    @Redirect(method = "populateBiomesSync", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/gen/noise/NoiseConfig;allocatePool()Lnet/minecraft/world/gen/sampler/SampleBufferPool;"))
    private SampleBufferPool redirectPoolAlloc(NoiseConfig instance) {
        return ObjectCachingUtils.borrowCachedOrNewSampleBufferPool();
    }

    @Redirect(method = "populateBiomesSync", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/gen/noise/NoiseConfig;reclaimPool(Lnet/minecraft/world/gen/sampler/SampleBufferPool;)V"))
    private void redirectPoolRelease(NoiseConfig instance, SampleBufferPool pool) {
        ObjectCachingUtils.returnCachedSampleBufferPool(pool);
    }

}
