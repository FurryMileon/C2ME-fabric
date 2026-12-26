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
public abstract class MixinArrayPalette<T> {
    @Shadow @Final private T[] array;
    @Shadow @Final private int indexBits;
    @Shadow private int size;
    // The id index() last returned, or -1 once a packet has been read into this palette.
    @Unique private int c2me$lastId;

    // A packet may bring the entries in any order, or one of them twice, and may call index() while it is
    // only partly read. Nothing is remembered from then on, so the scan alone picks the id.
    @Inject(method = "readPacket", at = @At("HEAD"))
    private void c2me$stopRemembering(PacketByteBuf input, IndexedIterable<T> ids, CallbackInfo ci) {
        c2me$lastId = -1;
    }

    /**
     * @author C2ME contributors
     * @reason Terrain writes long runs of one block; only a change of block needs the scan.
     */
    @Overwrite
    public int index(T value, PaletteResizeListener<T> resize) {
        int last = c2me$lastId;
        if (Integer.compareUnsigned(last, size) < 0 && array[last] == value) return last;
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
        if (c2me$lastId != -1) c2me$lastId = id;
        return id;
    }
}
