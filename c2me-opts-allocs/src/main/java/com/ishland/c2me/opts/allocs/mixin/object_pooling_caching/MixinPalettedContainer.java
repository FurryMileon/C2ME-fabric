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

package com.ishland.c2me.opts.allocs.mixin.object_pooling_caching;

import com.ishland.c2me.opts.allocs.common.ObjectCachingUtils;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.minecraft.util.collection.EmptyPaletteStorage;
import net.minecraft.util.collection.PackedIntegerArray;
import net.minecraft.util.collection.PaletteStorage;
import net.minecraft.world.chunk.Palette;
import net.minecraft.world.chunk.PaletteResizeListener;
import net.minecraft.world.chunk.PaletteProvider;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.ReadableContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Arrays;
import java.util.function.IntConsumer;

@Mixin(PalettedContainer.class)
public class MixinPalettedContainer<T> {
    @WrapOperation(method = "count", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/collection/PaletteStorage;forEach(Ljava/util/function/IntConsumer;)V"))
    private void countLocalIds(PaletteStorage storage, IntConsumer increment, Operation<Void> original,
                               @Local Int2IntOpenHashMap counts) {
        if (storage.getClass() != PackedIntegerArray.class || storage.getSize() != 4096 || storage.getElementBits() > 8) {
            original.call(storage, increment);
            return;
        }
        // Insert into the original map in first-seen order, preserving its iteration order.
        var histogram = ObjectCachingUtils.LOCAL_COUNTS.get();
        if (histogram == null) {
            original.call(storage, increment);
            return;
        }
        ObjectCachingUtils.LOCAL_COUNTS.set(null);
        try {
            storage.forEach(histogram);
            histogram.copyTo(counts);
        } finally {
            histogram.clear();
            ObjectCachingUtils.LOCAL_COUNTS.set(histogram);
        }
    }

    @WrapMethod(method = "serialize")
    private ReadableContainer.Serialized<T> leaseIndices(PaletteProvider<T> provider, Operation<ReadableContainer.Serialized<T>> original) {
        var scratch = ObjectCachingUtils.PALETTE_INDICES.get();
        if (!scratch.begin()) return original.call(provider);
        try {
            return original.call(provider);
        } finally {
            // PackedIntegerArray has copied the indices. The escaping long stream owns its data.
            scratch.end();
        }
    }

    @WrapOperation(method = "serialize", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/chunk/PalettedContainer;repack(Lnet/minecraft/util/collection/PaletteStorage;Lnet/minecraft/world/chunk/Palette;Lnet/minecraft/world/chunk/Palette;)[I"), require = 0)
    private int[] reuseIndices(PaletteStorage storage, Palette<T> from, Palette<T> to, Operation<int[]> original) {
        if (storage.getClass() != PackedIntegerArray.class && storage.getClass() != EmptyPaletteStorage.class) {
            return original.call(storage, from, to);
        }
        int[] indices = ObjectCachingUtils.PALETTE_INDICES.get().take(storage.getSize());
        if (indices == null) return original.call(storage, from, to);

        PaletteResizeListener<T> resize = PaletteResizeListener.throwing();
        if (storage instanceof EmptyPaletteStorage) {
            Arrays.fill(indices, to.index(from.get(0), resize));
        } else {
            storage.writePaletteIndices(indices);
            // Assign palette IDs in first-occurrence order, not source palette order.
            int previous = -1, mapped = -1;
            for (int i = 0; i < indices.length; i++) {
                int id = indices[i];
                if (id != previous) {
                    previous = id;
                    mapped = to.index(from.get(id), resize);
                }
                indices[i] = mapped;
            }
        }
        return indices;
    }
}
