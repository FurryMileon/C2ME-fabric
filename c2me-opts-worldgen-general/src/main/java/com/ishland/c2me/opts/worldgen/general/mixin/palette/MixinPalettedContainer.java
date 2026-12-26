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

package com.ishland.c2me.opts.worldgen.general.mixin.palette;

import com.ishland.c2me.opts.worldgen.general.common.region.PalettePacking;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.chunk.PaletteProvider;
import net.minecraft.world.chunk.ReadableContainer;
import net.minecraft.world.chunk.ArrayPalette;
import net.minecraft.world.chunk.BiMapPalette;
import net.minecraft.world.chunk.Palette;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.SingularPalette;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Arrays;
import java.util.Optional;

/** Keep each common palette on a separate type profile; leave the volatile data snapshot intact. */
@Mixin(value = PalettedContainer.class, priority = 1000)
public abstract class MixinPalettedContainer {
    @Redirect(method = {"get(I)Ljava/lang/Object;", "swap(ILjava/lang/Object;)Ljava/lang/Object;"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/chunk/Palette;get(I)Ljava/lang/Object;"),
            require = 0, expect = 0)
    private Object c2me$readPalette(Palette<?> palette, int index) {
        if (palette instanceof ArrayPalette<?> linear) return linear.get(index);
        if (palette instanceof SingularPalette<?> single) return single.get(index);
        if (palette instanceof BiMapPalette<?> hashed) return hashed.get(index);
        return palette.get(index);
    }

    @SuppressWarnings("unchecked")
    @WrapMethod(method = "serialize", require = 0, expect = 0)
    private <T> ReadableContainer.Serialized<T> c2me$serialize(PaletteProvider<T> provider,
                                                            Operation<ReadableContainer.Serialized<T>> original) {
        PalettePacking.DiskPalette<T> packed = PalettePacking.pack((PalettedContainer<T>) (Object) this, provider);
        if (packed == null) return original.call(provider);
        return new ReadableContainer.Serialized<>(packed.entries(), Optional.ofNullable(packed.words()).map(Arrays::stream),
                packed.bits());
    }
}
