// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.waterline.mixin;

import com.ishland.c2me.opts.worldgen.kernels.waterline.ColumnAir;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = NoiseChunk.class, remap = false)
public abstract class MixinNoiseChunk {
    @WrapOperation(method = "<init>", require = 0, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/levelgen/NoiseChunk;findColumnMaxY(Lnet/minecraft/world/level/levelgen/densityfunction/DensityVolume;IILnet/minecraft/world/level/levelgen/densityfunction/ScopedDensityBuffer;Lnet/minecraft/world/level/levelgen/Aquifer;)I"))
    private static int c2me$columnTop(DensityVolume v, int x, int z, ScopedDensityBuffer density,
                                      Aquifer aquifer, Operation<Integer> original) {
        if (aquifer.getClass() != Aquifer.NoiseBasedAquifer.class || !(aquifer instanceof ColumnAir bound)
                || bound.c2me$columnAirFromY() == Integer.MAX_VALUE) {
            return original.call(v, x, z, density, aquifer);
        }
        int y = v.sizeY() - 1;
        int index = v.indexUnchecked(x, y, z);
        int lower = Math.max(1, bound.c2me$columnAirFromY() - v.minBlockY());
        // Never skip the last probe, even in an empty column: it sets shouldScheduleFluidUpdate.
        // prepareColumn needs the flag at every Y, so it deliberately doesn't use this shortcut.
        while (y >= lower && density.get(index) <= 0.0F) {
            --index;
            --y;
        }
        int bx = v.blockX(x), bz = v.blockZ(z);
        for (; y >= 0; --y, --index) {
            if (aquifer.computeSubstance(bx, v.blockY(y), bz, density.get(index)) != NoiseColumn.AIR) return y;
        }
        return -1;
    }
}
