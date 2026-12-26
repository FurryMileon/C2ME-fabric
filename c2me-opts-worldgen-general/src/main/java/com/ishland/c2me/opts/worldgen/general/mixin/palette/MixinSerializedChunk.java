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

import com.ishland.c2me.opts.worldgen.general.common.region.ContainerNbt;
import com.ishland.c2me.opts.worldgen.general.common.region.TickNbt;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.serialization.Codec;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.world.chunk.PalettesFactory;
import net.minecraft.world.chunk.SerializedChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SerializedChunk.class)
public abstract class MixinSerializedChunk {
    @Shadow @Final private PalettesFactory containerFactory;

    @WrapOperation(method = "serialize", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/nbt/NbtCompound;put(Ljava/lang/String;Lcom/mojang/serialization/Codec;Ljava/lang/Object;)V"), require = 0, expect = 0)
    private <T> void c2me$putContainer(NbtCompound tag, String key, Codec<T> codec, T value, Operation<Void> original) {
        NbtCompound encoded = ContainerNbt.encode(this.containerFactory, codec, value);
        if (encoded != null) tag.put(key, encoded);
        else original.call(tag, key, codec, value);
    }

    @WrapOperation(method = "serializeTicks", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/nbt/NbtCompound;put(Ljava/lang/String;Lcom/mojang/serialization/Codec;Ljava/lang/Object;)V"), require = 0, expect = 0)
    private static <T> void c2me$putTicks(NbtCompound tag, String key, Codec<T> codec, T value, Operation<Void> original) {
        NbtList encoded = TickNbt.encode(codec, value);
        if (encoded != null) tag.put(key, encoded);
        else original.call(tag, key, codec, value);
    }
}
