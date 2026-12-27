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

package com.ishland.c2me.opts.worldgen.general.common.ridges;

import com.ishland.c2me.base.common.theinterface.ITerrainMinimum;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.Upscaler;
import net.minecraft.world.gen.densityfunction.BinaryOperationDensityFunction;
import net.minecraft.world.gen.densityfunction.ConstantDensityFunction;
import net.minecraft.world.gen.densityfunction.RangeChoiceDensityFunction;
import net.minecraft.world.gen.densityfunction.UnaryOperationDensityFunction;
import net.minecraft.world.gen.densityfunction.UpscaleDensityFunction;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.SamplingContext;
import org.junit.jupiter.api.Test;

import static net.minecraft.world.gen.densityfunction.UpscaleDensityFunction.Mode.INTERPOLATE_LINEAR;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TerrainMinimumTest {
    private static UpscaleDensityFunction.GeneralSampler grid(Upscaler.Cache cache, float value) {
        var horizontal = new UpscaleDensityFunction.Axis(INTERPOLATE_LINEAR, 4);
        var vertical = new UpscaleDensityFunction.Axis(INTERPOLATE_LINEAR, 8);
        return new UpscaleDensityFunction.GeneralSampler(new ConstantDensityFunction.Sampler(value),
                cache.get(INTERPOLATE_LINEAR, INTERPOLATE_LINEAR, INTERPOLATE_LINEAR, 4, 8, 4),
                horizontal, vertical, horizontal, cache);
    }

    @Test
    void inactiveRidgeUsesTheSampledTerrainAndOnlyAddsZeroForAnEmptyBeard() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        var cache = new Upscaler.Cache();
        var a = new UnaryOperationDensityFunction.AbsSampler(grid(cache, 1f));
        var b = new UnaryOperationDensityFunction.AbsSampler(grid(cache, 2f));
        var ridge = new BinaryOperationDensityFunction.AddSampler(grid(cache, 0f),
                new BinaryOperationDensityFunction.ScaleSampler(new BinaryOperationDensityFunction.Max(a, b, 2f), 1.5f));
        var gate = new RangeChoiceDensityFunction.VariableSampler(grid(cache, -1f), -2f, 0f,
                new ConstantDensityFunction.Sampler(-0f), ridge);
        var region = new SamplingRegion(16, 384, 16, -16, -64, 0);
        var output = SampleBuffer.withCount(region.getVolume());
        ITerrainMinimum.Kernel inactive = (d, p, w, x, z, dst, lo, hi, flat, factor, zero) -> {
            throw new AssertionError("The gate selected only the flat branch");
        };
        for (float primary : new float[]{-2f, 0.5f}) {
            var terrain = new UnaryOperationDensityFunction.SqueezeSampler(grid(cache, primary));
            var min = new BinaryOperationDensityFunction.Min(terrain, gate, -0f);
            var wrapped = new SamplingRegion(16, 384, 16, Integer.MAX_VALUE - 3, -64, 0);
            output.set(0, 19f);
            assertFalse(RidgeProgram.minimum(min, SamplingContext.EMPTY, output, wrapped, false, inactive));
            assertEquals(19f, output.get(0));
            for (boolean empty : new boolean[]{false, true}) {
                assertTrue(RidgeProgram.minimum(min, SamplingContext.EMPTY, output, region, empty, inactive));
                float expected = primary < 0 ? -0.5f + 1f / 24f : empty ? 0f : -0f;
                for (int i = 0; i < output.count(); i++) assertEquals(expected, output.get(i));
            }
        }
    }
}
