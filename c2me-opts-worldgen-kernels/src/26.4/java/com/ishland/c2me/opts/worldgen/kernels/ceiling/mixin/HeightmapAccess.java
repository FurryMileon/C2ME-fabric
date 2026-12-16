// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.ceiling.mixin;

import net.minecraft.util.BitStorage;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = Heightmap.class, remap = false)
public interface HeightmapAccess {
    @Accessor("chunk") ChunkAccess c2me$heightmapChunk();
    @Accessor("data") BitStorage c2me$heightmapData();
}
