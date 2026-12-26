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

package com.ishland.c2me.opts.worldgen.general.mixin.density;

import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.noise.SamplingRegion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = SamplingRegion.class, priority = 1000)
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

    @Shadow public abstract int getIndex(int x, int y, int z);

    @Shadow
    private boolean preciselyContains(int x, int y, int z) {
        throw new AssertionError();
    }

    /**
     * @author C2ME
     * @reason Avoid remainder and division on power-of-two density grids.
     */
    @Overwrite
    public int getIndexFromBlockCoords(int x, int y, int z) {
        int dx = x - this.minBlockX;
        int dy = y - this.minBlockY;
        int dz = z - this.minBlockZ;
        int sx = this.stepBlockX;
        int sy = this.stepBlockY;
        int sz = this.stepBlockZ;
        if ((sx | sy | sz) == 1) {
            if (Integer.compareUnsigned(dx, this.sizeX) >= 0 || Integer.compareUnsigned(dy, this.sizeY) >= 0
                    || Integer.compareUnsigned(dz, this.sizeZ) >= 0) {
                return SamplingRegion.NOT_IN_REGION;
            }
            return this.getIndex(dx, dy, dz);
        }

        int mx = sx - 1;
        int my = sy - 1;
        int mz = sz - 1;
        if (((sx & mx) | (sy & my) | (sz & mz)) != 0) {
            return this.preciselyContains(dx, dy, dz)
                    ? this.getIndex(MathHelper.floorDiv(dx, sx), MathHelper.floorDiv(dy, sy), MathHelper.floorDiv(dz, sz))
                    : SamplingRegion.NOT_IN_REGION;
        }

        // Relative coordinates, not absolute world coordinates, must be in bounds and on the grid.
        // Keep vanilla's int extent arithmetic, including overflow for exceptional volumes.
        if (((dx & mx) | (dy & my) | (dz & mz)) != 0 || (dx | dy | dz) < 0
                || dx >= this.sizeX * sx || dy >= this.sizeY * sy || dz >= this.sizeZ * sz) {
            return SamplingRegion.NOT_IN_REGION;
        }
        return this.getIndex(dx >>> Integer.numberOfTrailingZeros(sx),
                dy >>> Integer.numberOfTrailingZeros(sy), dz >>> Integer.numberOfTrailingZeros(sz));
    }
}
