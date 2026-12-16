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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.ceiling;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.mixin.region.HeightOwner;
import com.ishland.c2me.opts.worldgen.vanilla.common.ceiling.PackedHeightScan;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.collection.PackedIntegerArray;
import net.minecraft.util.collection.PaletteStorage;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.HeightLimitView;
import net.minecraft.world.Heightmap;
import net.minecraft.world.RegistryWorldView;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;
import net.minecraft.world.WorldAccess;
import net.minecraft.world.WorldView;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.dimension.DimensionType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = ChunkRegion.class, priority = 1000)
public abstract class MixinWorldGenRegionHeightSearch {
    @Shadow @Final private ServerWorld world;
    @Unique private static final boolean c2me$plainHeightScan = WorldgenMixins.unmodified(ChunkRegion.class,
            ChunkSectionPos.class, Heightmap.class, PaletteStorage.class, PackedIntegerArray.class, Chunk.class,
            ProtoChunk.class, HeightLimitView.class, ServerWorld.class, World.class, WorldView.class,
            ServerWorldAccess.class, RegistryWorldView.class, WorldAccess.class, DimensionType.class,
            RegistryEntry.Direct.class, RegistryEntry.Reference.class);

    // The chunk warning, lookup and heightmap priming precede the xTo store. Skip only a
    // proven miss; vanilla still controls which chunk and column to read next on a hit.
    @ModifyVariable(method = "containsYRangeInArea", at = @At(value = "STORE", ordinal = 0), index = 15,
            require = 0, allow = 1)
    private int c2me$rejectPackedHeightmap(int xTo, Heightmap.Type type, int minX, int minZ, int maxX, int maxZ,
                                         int minY, int maxY, @Local(index = 9) int zFrom, @Local(index = 10) int zTo,
                                         @Local(index = 12) Chunk chunk, @Local(index = 13) Heightmap map,
                                         @Local(index = 14) int xFrom) {
        if (type != Heightmap.Type.OCEAN_FLOOR_WG || !c2me$plainHeightScan
                || ((Object) this).getClass() != ChunkRegion.class || world.getClass() != ServerWorld.class
                || chunk.getClass() != ProtoChunk.class || map == null || map.getClass() != Heightmap.class
                || ((HeightOwner) chunk).c2me$heightOwner() != world) return xTo;
        if (xFrom > xTo || zFrom > zTo || xFrom == Integer.MIN_VALUE
                || xTo == Integer.MAX_VALUE || zTo == Integer.MAX_VALUE) return xTo;

        HeightmapAccess access = (HeightmapAccess) map;
        if (access.c2me$heightmapChunk() != chunk || !(access.c2me$heightmapData() instanceof PackedIntegerArray storage)
                || storage.getClass() != PackedIntegerArray.class || storage.getElementBits() != PackedHeightScan.BITS
                || storage.getSize() != 256) return xTo;
        Class<?> holder = world.getDimensionEntry().getClass();
        if (holder != RegistryEntry.Reference.class && holder != RegistryEntry.Direct.class) return xTo;
        int floorY = chunk.getBottomY();
        if (floorY > Integer.MAX_VALUE - PackedHeightScan.MAX_OFFSET) return xTo;

        return PackedHeightScan.matches(storage.getData(), xFrom & 15, zFrom & 15, xTo & 15, zTo & 15, floorY, minY, maxY)
                ? xTo : xFrom - 1;
    }
}
