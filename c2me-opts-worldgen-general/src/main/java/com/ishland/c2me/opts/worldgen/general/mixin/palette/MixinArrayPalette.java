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

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.collection.IndexedIterable;
import net.minecraft.world.chunk.ArrayPalette;
import net.minecraft.world.chunk.PaletteResizeListener;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ArrayPalette.class)
public abstract class MixinArrayPalette<T> {

    @Shadow @Final private T[] array;
    @Shadow private int size;

    // The first position of its entry, or -1 once a packet has been read into this palette.
    @Unique private int c2me$lastId;

    // Terrain writes long runs of one block; only a change of block needs the scan.
    @WrapMethod(method = "index", require = 1)
    private int c2me$lastHit(T value, PaletteResizeListener<T> resize, Operation<Integer> original) {
        int last = this.c2me$lastId;
        if (last >= 0 && last < this.size && this.array[last] == value) return last;
        int id = original.call(value, resize);
        // After a resize the id belongs to the new palette.
        if (last >= 0 && id < this.size && this.array[id] == value) this.c2me$lastId = id;
        return id;
    }

    // A packet may bring one entry twice and call index() while it is only partly read.
    @Inject(method = "readPacket", at = @At("HEAD"), require = 1)
    private void c2me$forget(PacketByteBuf buf, IndexedIterable<T> ids, CallbackInfo ci) {
        this.c2me$lastId = -1;
    }

}
