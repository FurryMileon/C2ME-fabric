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

package com.ishland.c2me.opts.worldgen.general.mixin.region;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.common.region.RegionView;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.collection.BoundedRegionArray;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkGenerationStep;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.GenerationDependencies;
import net.minecraft.world.chunk.ProtoChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = ChunkRegion.class, priority = 1000)
public abstract class MixinChunkRegion implements RegionView {
    @Shadow @Final private Chunk centerPos;
    @Shadow @Final private ServerWorld world;
    @Shadow @Final private ChunkGenerationStep generationStep;
    @Shadow @Final private int centerX;
    @Shadow @Final private int centerZ;
    @Shadow @Final private int blockStateWriteRadius;
    @Shadow @Final private BoundedRegionArray<Chunk> chunks;
    @Unique private static final boolean c2me$inlineCenter =
            WorldgenMixins.unmodified(ChunkRegion.class, "assertInSafeArea");
    @Unique private static final boolean c2me$inlineZone = c2me$inlineCenter
            && WorldgenMixins.unmodified(ChunkRegion.class, "isWithinSafeArea");
    // The dependency lookup of ChunkRegion.getChunk, and the reads of the chunk it finds.
    @Unique private static final boolean c2me$plainLookup = c2me$inlineCenter
            && WorldgenMixins.unmodified(ChunkRegion.class, "getChunk")
            & WorldgenMixins.unmodified(ProtoChunk.class, "getPos", "getBlockState", "getFluidState", "getSection",
            "getSectionArray", "getSectionIndex", "isOutOfHeightLimit", "getBottomY", "getHeight", "getTopYInclusive",
            "getBottomSectionCoord", "sectionCoordToIndex", "getHeightLimitView")
            & WorldgenMixins.unmodified(ChunkPos.class, "getChebyshevDistance")
            & WorldgenMixins.unmodified(BoundedRegionArray.class, "get", "isWithinBounds")
            & WorldgenMixins.unmodified(ChunkGenerationStep.class, "directDependencies", "targetStatus")
            & WorldgenMixins.unmodified(GenerationDependencies.class, "get", "size")
            & WorldgenMixins.unmodified(ChunkStatus.class, "isAtMost");

    @Override public ProtoChunk c2me$featureChunk(int x, int z) {
        if (!c2me$plainLookup || centerPos.getClass() != ProtoChunk.class || !chunks.isWithinBounds(x, z)
                || generationStep.targetStatus() != ChunkStatus.FEATURES || world.getClass() != ServerWorld.class) return null;
        var hit = chunks.get(x, z);
        return hit != null && hit.getClass() == ProtoChunk.class && ((HeightOwner) hit).c2me$heightOwner() == world
                ? (ProtoChunk) hit : null;
    }

    @Override public boolean c2me$plainProtoChunk(int x, int z) {
        if (!c2me$plainLookup || centerPos.getClass() != ProtoChunk.class || !chunks.isWithinBounds(x, z)) return false;
        var hit = chunks.get(x, z);
        return hit != null && hit.getClass() == ProtoChunk.class;
    }

    @WrapOperation(method = {"getBlockState", "getFluidState", "getTopY"}, require = 0, expect = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/ChunkRegion;getChunk(II)Lnet/minecraft/world/chunk/Chunk;"))
    private Chunk c2me$readDependency(ChunkRegion owner, int x, int z, Operation<Chunk> original) {
        // The region constructor already mapped each holder at exactly its required
        // status. These readers only request EMPTY. Never skip the warning above
        // the lookup, and let vanilla diagnose a missing dependency or invalid index.
        if (c2me$plainLookup && owner.getClass() == ChunkRegion.class && centerPos.getClass() == ProtoChunk.class
                && chunks.isWithinBounds(x, z)) {
            Chunk chunk = chunks.get(x, z);
            if (chunk != null) return chunk;
        }
        return original.call(owner, x, z);
    }

    // Inside the FEATURES write radius the diagnostic is silent. Preserve the original check
    // outside the 3x3 footprint and the unconditional center exemption even with negative radii.
    @WrapWithCondition(method = {"getBlockState", "getFluidState"}, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/ChunkRegion;assertInSafeArea(II)V"), require = 0, expect = 0)
    private boolean c2me$checkNeighbor(ChunkRegion owner, int x, int z) {
        if (owner != (Object) this) return true;
        if (c2me$inlineZone && blockStateWriteRadius == 1) {
            return Integer.compareUnsigned(x - centerX + 1, 2) > 0 || Integer.compareUnsigned(z - centerZ + 1, 2) > 0;
        }
        return !c2me$inlineCenter || x != centerX || z != centerZ;
    }
}
