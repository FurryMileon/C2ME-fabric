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

package com.ishland.c2me.threading.lighting.mixin.vanilla_engine;

import com.ishland.c2me.threading.lighting.LightPaths;
import com.ishland.c2me.threading.lighting.EmitterScan;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.BlockState;
import net.minecraft.util.collection.EmptyPaletteStorage;
import net.minecraft.util.collection.PackedIntegerArray;
import net.minecraft.util.collection.PaletteStorage;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.AbortableBlockConsumer;
import net.minecraft.world.BlockQueries;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.BiConsumer;
import java.util.function.Predicate;

@Mixin(Chunk.class)
public abstract class MixinChunkLightSources {
    @WrapOperation(method = "forEachLightSource", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/chunk/Chunk;forEachBlockMatchingPredicate(Ljava/util/function/Predicate;Ljava/util/function/BiConsumer;)V"))
    private void c2me$markLightSearch(Chunk chunk, Predicate<BlockState> predicate,
                                      BiConsumer<BlockPos, BlockState> consumer, Operation<Void> original) {
        original.call(chunk, new EmitterScan(predicate), consumer);
    }

    @WrapOperation(method = "forEachBlockMatchingPredicate", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/BlockQueries;iterateOverSectionBlocks(Lnet/minecraft/world/chunk/ChunkSection;Lnet/minecraft/util/math/BlockPos;IIIIIILjava/util/function/Predicate;Lnet/minecraft/world/AbortableBlockConsumer;)Z"))
    private boolean c2me$scanStorage(ChunkSection section, BlockPos origin, int minX, int minY, int minZ,
                                     int maxX, int maxY, int maxZ, Predicate<BlockState> predicate,
                                     AbortableBlockConsumer consumer, Operation<Boolean> original) {
        if (LightPaths.SOURCE_SCAN && predicate instanceof EmitterScan sources && section.getClass() == ChunkSection.class
                && section.getBlockStateContainer().getClass() == PalettedContainer.class) {
            final var data = section.getBlockStateContainer().data;
            final PaletteStorage storage = data.storage();
            if (storage.getSize() == 4096 && (storage.getClass() == PackedIntegerArray.class
                    || storage.getClass() == EmptyPaletteStorage.class)) {
                @SuppressWarnings("unchecked")
                final var palette = (net.minecraft.world.chunk.Palette<BlockState>) data.palette();
                return sources.iterate(palette, storage, origin, consumer);
            }
        }
        return original.call(section, origin, minX, minY, minZ, maxX, maxY, maxZ, predicate, consumer);
    }
}
