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

package com.ishland.c2me.opts.worldgen.vanilla.common.aquifer;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.util.math.random.CheckedRandom;
import net.minecraft.world.gen.chunk.AquiferSampler;
import net.minecraft.world.gen.chunk.VerticalBlockSample;
import net.minecraft.world.gen.densityfunction.ConstantDensityFunction;
import net.minecraft.world.gen.densityfunction.DensityFunctionTypes;
import net.minecraft.world.gen.sampler.SamplingContext;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertSame;

class FluidPickerTest {
    @Test
    void requiredRedirectPicksTheGlobalFluidAboveTheAquifer() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        var zero = DensityFunctionTypes.zero();
        var config = new AquiferSampler.Config(zero, zero, zero, zero, zero, zero);
        var constant = new ConstantDensityFunction.Sampler(0.0f).withContext(SamplingContext.EMPTY);
        var water = new AquiferSampler.FluidLevel(100, Blocks.WATER.getDefaultState());
        var aquifer = config.createSampler(function -> constant, new CheckedRandom(42L).nextSplitter(),
                new SamplingRegion(1, 1, 1, 0, 96, 0), (x, y, z) -> water);
        assertSame(Blocks.LAVA.getDefaultState(), aquifer.apply(0, 96, 0, -1.0));
        assertSame(VerticalBlockSample.AIR, aquifer.apply(0, 100, 0, 0.0));
        assertSame(VerticalBlockSample.GROUND, aquifer.apply(0, 96, 0, 1.0));
    }
}
