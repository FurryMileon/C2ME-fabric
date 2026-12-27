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

package com.ishland.c2me.opts.worldgen.general.mixin.climate;

import com.ishland.c2me.base.mixin.access.IMultiNoiseBiomeSource;
import com.ishland.c2me.opts.worldgen.general.common.climate.ChunkClimate;
import com.ishland.c2me.opts.worldgen.general.common.climate.ClimateColumns;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.BiomeSupplier;
import net.minecraft.world.biome.source.MultiNoiseBiomeSource;
import net.minecraft.world.biome.source.util.MultiNoiseUtil.MultiNoiseSampler;
import net.minecraft.world.biome.source.util.MultiNoiseUtil.NoiseValuePoint;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiNoiseBiomeSource.class)
public class MixinMultiNoiseBiomeSource {
    @Inject(method = "getBoundedBiomeSupplier", at = @At("HEAD"), cancellable = true, require = 0, expect = 0)
    private void c2me$climateColumns(MultiNoiseSampler sampler, int x, int y, int z, int width, int height, int length,
                                     CallbackInfoReturnable<BiomeSupplier> cir) {
        var supplier = ClimateColumns.create((MultiNoiseBiomeSource) (Object) this, sampler,
                x, y, z, width, height, length);
        if (supplier != null) cir.setReturnValue(supplier);
    }

    // The chunk resolver just constructed this point and has no other use for it. Unpack it
    // before the first non-inlined call so the VM can scalar-replace it, even with a cold fallback.
    @WrapOperation(method = "method_1_10039", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/biome/source/MultiNoiseBiomeSource;getBiomeAtPoint(Lnet/minecraft/world/biome/source/util/MultiNoiseUtil$NoiseValuePoint;)Lnet/minecraft/registry/entry/RegistryEntry;"), require = 0, expect = 0)
    private RegistryEntry<Biome> c2me$lookup(MultiNoiseBiomeSource source, NoiseValuePoint point,
                                             Operation<RegistryEntry<Biome>> original,
                                             @Local(argsOnly = true, ordinal = 3) int quartX,
                                             @Local(argsOnly = true, ordinal = 5) int quartZ) {
        if (!ChunkClimate.PLAIN || source.getClass() != MultiNoiseBiomeSource.class) return original.call(source, point);
        return ChunkClimate.find(((IMultiNoiseBiomeSource) (Object) source).invokeGetBiomeEntries(),
                point.temperatureNoise(), point.humidityNoise(), point.continentalnessNoise(), point.erosionNoise(),
                point.depth(), point.weirdnessNoise(), (quartX & 3) << 2 | (quartZ & 3));
    }
}
