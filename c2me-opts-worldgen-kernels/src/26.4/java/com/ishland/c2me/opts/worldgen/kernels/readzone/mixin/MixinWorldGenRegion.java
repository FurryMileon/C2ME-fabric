// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.readzone.mixin;

import com.ishland.c2me.opts.worldgen.kernels.readzone.RegionView;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.status.ChunkDependencies;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.status.ChunkStep;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = WorldGenRegion.class, remap = false)
public abstract class MixinWorldGenRegion implements RegionView {
    @Shadow @Final private ChunkAccess center;
    @Shadow @Final private ServerLevel level;
    @Shadow @Final private ChunkStep generatingStep;
    @Shadow @Final private int centerChunkX;
    @Shadow @Final private int centerChunkZ;
    @Shadow @Final private StaticCache2D<ChunkAccess> cache;
    @Unique private static final boolean c2me$inlineCenter = RegionView.unmodified(WorldGenRegion.class);
    @Unique private static final boolean c2me$plainLookup = c2me$inlineCenter && RegionView.unmodified(
            StaticCache2D.class, ChunkAccess.class, ProtoChunk.class, ChunkPos.class, LevelReader.class,
            ChunkDependencies.class, ChunkStep.class, ChunkStatus.class);

    @Override public ProtoChunk c2me$featureChunk(int x, int z) {
        if (!c2me$plainLookup || center.getClass() != ProtoChunk.class || !cache.contains(x, z)
                || generatingStep.targetStatus() != ChunkStatus.FEATURES || level.getClass() != ServerLevel.class) return null;
        var hit = cache.get(x, z);
        return hit != null && hit.getClass() == ProtoChunk.class && ((HeightOwner) hit).c2me$heightOwner() == level
                ? (ProtoChunk) hit : null;
    }

    @Override public boolean c2me$plainProtoChunk(int x, int z) {
        if (!c2me$plainLookup || center.getClass() != ProtoChunk.class || !cache.contains(x, z)) return false;
        var hit = cache.get(x, z);
        return hit != null && hit.getClass() == ProtoChunk.class;
    }

    @WrapOperation(method = {"getBlockState", "getFluidState"}, require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/WorldGenRegion;getChunk(II)Lnet/minecraft/world/level/chunk/ChunkAccess;"))
    private ChunkAccess c2me$readDependency(WorldGenRegion owner, int x, int z, Operation<ChunkAccess> original) {
        // The region constructor already mapped each holder at exactly its required
        // status. These two readers only request EMPTY. Never skip the warning above
        // the lookup, and let vanilla diagnose a missing dependency or invalid index.
        if (c2me$plainLookup && owner.getClass() == WorldGenRegion.class && center.getClass() == ProtoChunk.class
                && cache.contains(x, z)) {
            ChunkAccess chunk = cache.get(x, z);
            if (chunk != null) return chunk;
        }
        return original.call(owner, x, z);
    }

    // The diagnostic immediately returns for the center, even at negative write
    // radius. Every other read still calls it, including all out-of-zone reads.
    @WrapWithCondition(method = {"getBlockState", "getFluidState"}, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/level/WorldGenRegion;warnIfReadOutsideWriteZone(II)V"), require = 0, expect = 2)
    private boolean c2me$checkNeighbor(WorldGenRegion owner, int x, int z) {
        return !c2me$inlineCenter || x != centerChunkX || z != centerChunkZ;
    }
}
