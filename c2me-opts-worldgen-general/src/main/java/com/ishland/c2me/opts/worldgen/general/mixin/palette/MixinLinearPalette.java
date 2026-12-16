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

import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.collection.IndexedIterable;
import net.minecraft.world.chunk.ArrayPalette;
import net.minecraft.world.chunk.PaletteResizeListener;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ArrayPalette.class, priority = 1000)
public abstract class MixinLinearPalette<T> {
    @Shadow @Final private T[] array;
    @Shadow @Final private int indexBits;
    @Shadow private int size;
    @Unique private int c2me$hint;

    // Decoding may reorder or duplicate entries. A lookup can reenter idFor
    // before read finishes: do not learn from a partially decoded palette.
    @Inject(method = "readPacket", at = @At("HEAD"))
    private void c2me$retireHint(PacketByteBuf input, IndexedIterable<T> ids, CallbackInfo ci) {
        c2me$hint = -1;
    }

    /**
     * @author C2ME contributors
     * @reason Repeat writes of one material should not linearly scan its dictionary.
     */
    @Overwrite
    public int index(T value, PaletteResizeListener<T> resize) {
        int hint = c2me$hint;
        if (Integer.compareUnsigned(hint, size) < 0 && array[hint] == value) return hint;
        return c2me$resolve(value, resize);
    }

    @Unique
    private int c2me$resolve(T value, PaletteResizeListener<T> resize) {
        int id = 0;
        while (id < size && array[id] != value) ++id;
        if (id == size) {
            if (id == array.length) return resize.onResize(indexBits + 1, value);
            array[id] = value;
            size = id + 1;
        }
        if (c2me$hint != -1) c2me$hint = id;
        return id;
    }
}
