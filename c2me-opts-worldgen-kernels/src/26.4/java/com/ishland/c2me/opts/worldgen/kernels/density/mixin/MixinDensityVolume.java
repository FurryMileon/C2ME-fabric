// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.density.mixin;

import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = DensityVolume.class, remap = false)
public abstract class MixinDensityVolume {
    @Shadow @Final private int sizeX;
    @Shadow @Final private int sizeY;
    @Shadow @Final private int sizeZ;
    @Shadow @Final private int minBlockX;
    @Shadow @Final private int minBlockY;
    @Shadow @Final private int minBlockZ;
    @Shadow @Final private int stepBlockX;
    @Shadow @Final private int stepBlockY;
    @Shadow @Final private int stepBlockZ;

    @Shadow public abstract int indexUnchecked(int x, int y, int z);

    @Shadow
    private boolean containsBlockRelative(int x, int y, int z) {
        throw new AssertionError();
    }

    /**
     * @author C2ME
     * @reason Avoid remainder and division on power-of-two density grids.
     */
    @Overwrite
    public int indexOfBlock(int x, int y, int z) {
        int dx = x - this.minBlockX;
        int dy = y - this.minBlockY;
        int dz = z - this.minBlockZ;
        int sx = this.stepBlockX;
        int sy = this.stepBlockY;
        int sz = this.stepBlockZ;
        if ((sx | sy | sz) == 1) {
            if (Integer.compareUnsigned(dx, this.sizeX) >= 0 || Integer.compareUnsigned(dy, this.sizeY) >= 0
                    || Integer.compareUnsigned(dz, this.sizeZ) >= 0) {
                return DensityVolume.NO_BLOCK;
            }
            return this.indexUnchecked(dx, dy, dz);
        }

        int mx = sx - 1;
        int my = sy - 1;
        int mz = sz - 1;
        if (((sx & mx) | (sy & my) | (sz & mz)) != 0) {
            return this.containsBlockRelative(dx, dy, dz)
                    ? this.indexUnchecked(Mth.floorDiv(dx, sx), Mth.floorDiv(dy, sy), Mth.floorDiv(dz, sz))
                    : DensityVolume.NO_BLOCK;
        }

        // Relative coordinates, not absolute world coordinates, must be in bounds and on the grid.
        // Keep vanilla's int extent arithmetic, including overflow for exceptional volumes.
        if (((dx & mx) | (dy & my) | (dz & mz)) != 0 || (dx | dy | dz) < 0
                || dx >= this.sizeX * sx || dy >= this.sizeY * sy || dz >= this.sizeZ * sz) {
            return DensityVolume.NO_BLOCK;
        }
        return this.indexUnchecked(dx >>> Integer.numberOfTrailingZeros(sx),
                dy >>> Integer.numberOfTrailingZeros(sy), dz >>> Integer.numberOfTrailingZeros(sz));
    }
}
