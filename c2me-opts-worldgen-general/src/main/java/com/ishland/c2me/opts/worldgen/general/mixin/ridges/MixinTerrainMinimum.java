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

package com.ishland.c2me.opts.worldgen.general.mixin.ridges;

import com.ishland.c2me.base.common.theinterface.ITerrainMinimum;
import com.ishland.c2me.opts.worldgen.general.common.ridges.RidgeProgram;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.densityfunction.BinaryOperationDensityFunction;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.SamplingContext;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(BinaryOperationDensityFunction.Min.class)
public abstract class MixinTerrainMinimum implements ITerrainMinimum {
    @Override
    public boolean c2me$fillMinimum(SamplingContext context, SampleBuffer output, SamplingRegion region,
                                    boolean addZero, Kernel kernel) {
        return RidgeProgram.minimum((BinaryOperationDensityFunction.Min) (Object) this,
                context, output, region, addZero, kernel);
    }
}
