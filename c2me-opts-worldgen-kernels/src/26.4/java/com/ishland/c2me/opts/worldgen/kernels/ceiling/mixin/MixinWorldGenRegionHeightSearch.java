// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.ceiling.mixin;

import com.ishland.c2me.opts.worldgen.kernels.ceiling.PackedHeightScan;
import com.ishland.c2me.opts.worldgen.kernels.readzone.RegionView;
import com.ishland.c2me.opts.worldgen.kernels.readzone.mixin.HeightOwner;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.BitStorage;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.CommonLevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = WorldGenRegion.class, remap = false)
public abstract class MixinWorldGenRegionHeightSearch {
    @Shadow @Final private ServerLevel level;
    @Unique private static final boolean c2me$plainHeightScan = RegionView.unmodified(WorldGenRegion.class,
            SectionPos.class, Heightmap.class, BitStorage.class, SimpleBitStorage.class, ChunkAccess.class,
            ProtoChunk.class, LevelHeightAccessor.class, ServerLevel.class, Level.class, LevelReader.class,
            ServerLevelAccessor.class, CommonLevelAccessor.class, LevelAccessor.class, DimensionType.class,
            Holder.Direct.class, Holder.Reference.class);

    // The chunk warning, lookup and heightmap priming precede the xTo store. Skip only a
    // proven miss; vanilla still controls which chunk and column to read next on a hit.
    @ModifyVariable(method = "anyHeightMatches", at = @At(value = "STORE", ordinal = 0), index = 15,
            require = 0, allow = 1)
    private int c2me$rejectPackedHeightmap(int xTo, Heightmap.Types type, int minX, int minZ, int maxX, int maxZ,
                                         int minY, int maxY, @Local(index = 9) int zFrom, @Local(index = 10) int zTo,
                                         @Local(index = 12) ChunkAccess chunk, @Local(index = 13) Heightmap map,
                                         @Local(index = 14) int xFrom) {
        if (type != Heightmap.Types.OCEAN_FLOOR_WG || !c2me$plainHeightScan
                || ((Object) this).getClass() != WorldGenRegion.class || level.getClass() != ServerLevel.class
                || chunk.getClass() != ProtoChunk.class || map == null || map.getClass() != Heightmap.class
                || ((HeightOwner) chunk).c2me$heightOwner() != level) return xTo;
        if (xFrom > xTo || zFrom > zTo || xFrom == Integer.MIN_VALUE
                || xTo == Integer.MAX_VALUE || zTo == Integer.MAX_VALUE) return xTo;

        HeightmapAccess access = (HeightmapAccess) map;
        if (access.c2me$heightmapChunk() != chunk || !(access.c2me$heightmapData() instanceof SimpleBitStorage storage)
                || storage.getClass() != SimpleBitStorage.class || storage.getBits() != PackedHeightScan.BITS
                || storage.getSize() != 256) return xTo;
        Class<?> holder = level.dimensionTypeRegistration().getClass();
        if (holder != Holder.Reference.class && holder != Holder.Direct.class) return xTo;
        int floorY = chunk.getMinY();
        if (floorY > Integer.MAX_VALUE - PackedHeightScan.MAX_OFFSET) return xTo;

        return PackedHeightScan.matches(storage.getRaw(), xFrom & 15, zFrom & 15, xTo & 15, zTo & 15, floorY, minY, maxY)
                ? xTo : xFrom - 1;
    }
}
