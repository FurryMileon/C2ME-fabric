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

import com.ishland.c2me.base.common.theinterface.INativeBiomeView;
import com.ishland.c2me.opts.natives_math.common.Bindings;
import net.minecraft.world.gen.GenerationBiomeView;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(GenerationBiomeView.class)
public class MixinGenerationBiomeView implements INativeBiomeView {

    @Override
    public boolean c2me$fiddleCell(double[] jitters, int cell, int height, byte[] section, int offset, long lut,
                                   double x, double y, double z, int sizeX, int sizeY, int sizeZ) {
        return Bindings.biomeFiddleCell(jitters, cell, height, section, offset, lut, x, y, z, sizeX, sizeY, sizeZ);
    }

}
