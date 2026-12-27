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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.carver;

import com.ishland.c2me.opts.worldgen.vanilla.common.carver.CarverStarts;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.ChunkRandom;
import net.minecraft.world.gen.carver.Carver;
import net.minecraft.world.gen.chunk.NoiseChunkGenerator;
import net.minecraft.world.gen.noise.NoiseConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Collections;

@Mixin(NoiseChunkGenerator.class)
public abstract class MixinNoiseChunkGenerator {
    @Unique private volatile CarverStarts c2me$carverStarts;

    @ModifyExpressionValue(method = "generateCarvingMask", require = 0, expect = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/biome/GenerationSettings;getCarversForStep()Ljava/lang/Iterable;"))
    private Iterable<RegistryEntry<Carver>> c2me$skipEmptySource(Iterable<RegistryEntry<Carver>> entries,
            @Local(argsOnly = true) NoiseConfig config, @Local(ordinal = 1) ChunkPos source, @Local ChunkRandom random) {
        if (!CarverStarts.PLAIN) return entries;
        CarverStarts starts = this.c2me$carverStarts;
        if (starts == null) this.c2me$carverStarts = starts = new CarverStarts();
        return starts.skip(entries, source, config.getSeed(), random) ? Collections.emptyList() : entries;
    }
}
