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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.aquifer.column;

import com.ishland.c2me.opts.worldgen.vanilla.common.aquifer.surface.SurfacePages;
import net.minecraft.world.gen.densityfunction.DensityFunction;
import net.minecraft.world.gen.noise.NoiseConfig;
import net.minecraft.world.gen.sampler.Sampler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(NoiseConfig.class)
public abstract class MixinNoiseConfig implements SurfacePages.Owner {
    @Unique private volatile SurfacePages c2me$surfacePages;

    @Override
    public SurfacePages c2me$surfacePages(DensityFunction surfaceLevel) {
        SurfacePages pages = this.c2me$surfacePages;
        if (pages == null || !pages.of(surfaceLevel)) {
            Sampler source = ((NoiseConfig) (Object) this).getOrCompile(surfaceLevel);
            this.c2me$surfacePages = pages = new SurfacePages(surfaceLevel, source);
        }
        return pages;
    }
}
