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

package com.ishland.c2me.opts.natives_math.mixin;

import com.ishland.c2me.base.common.theinterface.INativeAquiferColumn;
import com.ishland.c2me.opts.natives_math.common.Bindings;
import net.minecraft.world.gen.chunk.AquiferSampler;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(AquiferSampler.Impl.class)
public abstract class MixinAquiferSamplerImpl implements INativeAquiferColumn {

    @Override
    public int c2me$airSuffix(float[] densities, int offset, int count) {
        return Bindings.aquiferAirSuffix(densities, offset, count);
    }

    @Override
    public boolean c2me$openings(float[] densities, int offset, int count, long[] masks) {
        return Bindings.aquiferOpenings(densities, offset, count, masks);
    }

    @Override
    public boolean c2me$rankColumn(short[] positions, int[] out, int base, int width, int stride, int bx, int bz) {
        return Bindings.rankAquiferColumn(positions, out, base, width, stride, bx, bz);
    }
}
