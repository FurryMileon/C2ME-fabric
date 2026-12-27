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

package com.ishland.c2me.opts.worldgen.general.mixin.fiddle;

import net.minecraft.world.biome.source.BiomeAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

// Keep the vanilla methods protected: a protected @Overwrite must still be able to replace them.
@Mixin(BiomeAccess.class)
public interface BiomeAccessInvoker {
    @Invoker("mixSeed1")
    static long c2me$mixSeed1(long seed, int x, int y, int z) {
        throw new AbstractMethodError();
    }

    @Invoker("mixSeed2")
    static long c2me$mixSeed2(long seed, long mixed) {
        throw new AbstractMethodError();
    }

    @Invoker("latticePointJitter")
    static double c2me$latticePointJitter(long mixed) {
        throw new AbstractMethodError();
    }
}
