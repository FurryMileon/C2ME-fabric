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

import com.ishland.c2me.base.common.theinterface.INativeBiomeView;
import com.ishland.c2me.opts.worldgen.general.common.fiddle.BiomeUpscale;
import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.BiomeSupplier;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.ReadableContainer;
import net.minecraft.world.gen.GenerationBiomeView;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = GenerationBiomeView.class, priority = 1000)
public abstract class MixinCachedChunkBiomeResolver {

    @Shadow @Final private RegistryEntry<Biome>[] biomes;
    @Shadow @Final private double[] jitters;
    @Shadow @Final private int biomeHeight;
    @Shadow @Final private int baseBiomeX;
    @Shadow @Final private int baseBiomeY;
    @Shadow @Final private int baseBiomeZ;

    @Unique private BiomeUpscale c2me$upscale;

    // Only our exact resolver uses section-local jitter. Subclasses and other mods keep the full
    // vanilla array, including when they replace generate() or read the fields themselves.
    @Expression("? * 3")
    @ModifyExpressionValue(method = "<init>", at = @At("MIXINEXTRAS:EXPRESSION"), require = 0, expect = 0,
            slice = @Slice(from = @At(value = "FIELD", target = "Lnet/minecraft/world/gen/GenerationBiomeView;biomes:[Lnet/minecraft/registry/entry/RegistryEntry;"),
                    to = @At(value = "FIELD", target = "Lnet/minecraft/world/gen/GenerationBiomeView;jitters:[D")))
    private int c2me$jitterCount(int count) {
        return (Object) this.getClass() == GenerationBiomeView.class && BiomeUpscale.PLAIN
                ? BiomeUpscale.JITTER_COUNT : count;
    }

    @Inject(method = "generate", at = @At("HEAD"), cancellable = true, require = 1)
    private void c2me$readNeighbors(BiomeSupplier source, long seed, CallbackInfo ci) {
        this.c2me$upscale = null;
        // Preserve virtual getBiome dispatch on extension resolvers.
        if ((Object) this.getClass() != GenerationBiomeView.class || !BiomeUpscale.PLAIN) return;
        this.c2me$upscale = new BiomeUpscale(this.biomes, this.jitters, this.biomeHeight,
                this.baseBiomeX, this.baseBiomeY, this.baseBiomeZ, seed,
                (Object) this instanceof INativeBiomeView kernel ? kernel : null);
        this.c2me$upscale.read(source);
        ci.cancel();
    }

    @Inject(method = "generateBiomes", at = @At("HEAD"), cancellable = true, require = 1)
    private void c2me$upscaleSection(ReadableContainer<RegistryEntry<Biome>> template, int west, int bottom, int north,
                                    CallbackInfoReturnable<PalettedContainer<RegistryEntry<Biome>>> cir) {
        final BiomeUpscale upscale = this.c2me$upscale;
        if (upscale == null) return;
        final PalettedContainer<RegistryEntry<Biome>> section = upscale.section(template, west, bottom, north);
        if (section != null) cir.setReturnValue(section);
    }

    @Inject(method = "getLatticePointDistance", at = @At("HEAD"), cancellable = true, require = 1)
    private void c2me$pointDistance(int cell, double x, double y, double z, CallbackInfoReturnable<Double> cir) {
        if (this.c2me$upscale != null) cir.setReturnValue(this.c2me$upscale.distance(cell, x, y, z));
    }
}
