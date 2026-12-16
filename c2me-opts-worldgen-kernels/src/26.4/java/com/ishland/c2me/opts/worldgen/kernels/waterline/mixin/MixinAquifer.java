// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.waterline.mixin;

import com.ishland.c2me.opts.worldgen.kernels.waterline.ColumnAir;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.densityfunction.DensitySamplerSet;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = Aquifer.NoiseBasedAquifer.class, remap = false)
public abstract class MixinAquifer implements ColumnAir {
    @Shadow @Final private Long2IntMap surfaceLevelCache;
    @Shadow @Final private static int[][] SURFACE_SAMPLING_OFFSETS_IN_CHUNKS;
    @Unique private static final boolean c2me$hasNeighbors = c2me$containsNeighborhood();
    @Unique private int c2me$airFromY = Integer.MAX_VALUE;

    @Unique private static boolean c2me$containsNeighborhood() {
        int bits = 0;
        for (int[] offset : SURFACE_SAMPLING_OFFSETS_IN_CHUNKS) {
            int x = offset[0] + 1, z = offset[1] + 1;
            if (x >= 0 && x < 3 && z >= 0 && z < 3) bits |= 1 << (3 * x + z);
        }
        return bits == 0x1ff;
    }

    @ModifyExpressionValue(method = "<init>", require = 0, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/levelgen/Aquifer$NoiseBasedAquifer;maxSurfaceLevel(IIII)I"))
    private int c2me$rememberSurface(int peak, DensitySamplerSet samplers, Aquifer.Config config,
                                     PositionalRandomFactory random, DensityVolume volume, Aquifer.FluidPicker picker) {
        if (!ColumnAir.SUPPORTED) return peak;
        int surface = peak;
        int x0 = volume.minBlockX(), z0 = volume.minBlockZ();
        if (c2me$hasNeighbors && ((x0 | z0) & 15) == 0 && volume.sizeX() == 16 && volume.sizeZ() == 16
                && volume.stepBlockX() == 1 && volume.stepBlockZ() == 1) {
            // Centers are in chunks [-1,1]^2, jittered by 0..9. For every center
            // computeFluid samples an offset back into this chunk, so its minimum
            // cannot exceed the maximum over these nine cached quart positions.
            surface = Integer.MIN_VALUE;
            for (int x = 0; x <= 8; x += 4) {
                for (int z = 0; z <= 8; z += 4) {
                    int h = surfaceLevelCache.getOrDefault(ChunkPos.pack(x0 + x, z0 + z), peak);
                    surface = Math.max(surface, h);
                }
            }
        }
        c2me$airFromY = ColumnAir.limit(surface, samplers, config, random, volume, picker);
        return peak;
    }

    @Override public int c2me$columnAirFromY() { return c2me$airFromY; }
}
