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

package com.ishland.c2me.opts.worldgen.general.common.region;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.mojang.serialization.Codec;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtLongArray;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.chunk.PaletteProvider;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.PalettesFactory;
import org.jetbrains.annotations.Nullable;

/**
 * The NBT of a chunk section's block and biome containers as the factory's codecs lay it out, assembled here
 * from the disk palette. A palette entry goes through its codec only the first time it is saved.
 */
public final class ContainerNbt {
    private ContainerNbt() {}

    // Vanilla reaches these codecs through NbtCompound.put; both are bypassed.
    private static final boolean PLAIN = WorldgenMixins.unmodified(PalettedContainer.class, "serialize",
            "createCodec", "createPalettedContainerCodec", "createReadableContainerCodec")
            & WorldgenMixins.unmodified(NbtCompound.class, "put")
            & WorldgenMixins.unmodified(PalettesFactory.class, NbtOps.class);

    /** Null if the caller has to use the codec. */
    public static <T> @Nullable NbtCompound encode(PalettesFactory factory, Codec<T> codec, T value) {
        if (!PLAIN || value.getClass() != PalettedContainer.class) return null;
        PaletteProvider<?> provider;
        if (codec == factory.blockStatesContainerCodec()) provider = factory.blockStatesStrategy();
        else if (codec == factory.biomeContainerCodec()) provider = factory.biomeStrategy();
        else if (codec == factory.noiseBiomeContainerCodec()) provider = factory.noiseBiomeStrategy();
        else return null;
        return encode(codec, (PalettedContainer<?>) value, provider);
    }

    @SuppressWarnings("unchecked")
    private static <E> @Nullable NbtCompound encode(Codec<?> codec, PalettedContainer<E> container,
                                                    PaletteProvider<?> provider) {
        PaletteProvider<E> strategy = (PaletteProvider<E>) provider;
        PalettePacking.DiskPalette<E> packed = PalettePacking.pack(container, strategy);
        if (packed == null) return null;
        NbtList palette = new NbtList();
        for (E value : packed.entries()) {
            if (!(value instanceof SavedTagHolder holder)) return null;
            NbtElement element = holder.c2me$savedTag();
            if (element == null) {
                element = encodeEntry((Codec<PalettedContainer<E>>) codec, new PalettedContainer<>(value, strategy));
                if (element == null) return null;
                holder.c2me$savedTag(element);
            }
            palette.add(element.copy()); // Callers may change the result, not the tag kept on the entry.
        }
        NbtCompound tag = new NbtCompound();
        tag.put("palette", palette);
        if (packed.words() != null) tag.put("data", new NbtLongArray(packed.words()));
        return tag;
    }

    private static <E> @Nullable NbtElement encodeEntry(Codec<PalettedContainer<E>> codec, PalettedContainer<E> single) {
        if (codec.encodeStart(NbtOps.INSTANCE, single).result().orElse(null) instanceof NbtCompound tag
                && tag.getSize() == 1 && tag.get("palette") instanceof NbtList palette && palette.size() == 1) {
            return palette.get(0);
        }
        return null;
    }
}
