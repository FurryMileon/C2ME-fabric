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

package com.ishland.c2me.opts.worldgen.vanilla.common.terrain;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.BlockState;
import net.minecraft.world.chunk.ChunkSection;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/** Extra conditions for replacing several setBlockState calls by one palette write. */
public final class SectionWrites {
    private SectionWrites() {}

    private record Tracking(MethodHandle flags, MethodHandle listener) {}
    private static final Tracking TRACKING = tracking();
    public static final boolean SUPPORTED = WorldgenMixins.unmodifiedExcept(SectionWrites::counterMixin,
            ChunkSection.class, "setBlockState");

    private static boolean counterMixin(String name) {
        return TRACKING != null && switch (name) {
            case "net.caffeinemc.mods.lithium.mixin.world.chunk_ticking.random_block_ticking.LevelChunkSectionMixin",
                 "net.caffeinemc.mods.lithium.mixin.util.block_tracking.LevelChunkSectionMixin",
                 "net.caffeinemc.mods.lithium.mixin.util.section_data_storage.LevelChunkSectionMixin" -> true;
            default -> false;
        };
    }

    private static Tracking tracking() {
        if (!FabricLoader.getInstance().isModLoaded("lithium")) return null;
        try {
            var lookup = MethodHandles.publicLookup();
            var flags = lookup.findVirtual(BlockState.class, "lithium$getAllFlags", MethodType.methodType(int.class));
            var data = ChunkSection.class.getMethod("lithium$getSectionData");
            var type = data.getReturnType();
            if (!type.getName().equals("net.caffeinemc.mods.lithium.common.world.section.LithiumSectionData$SectionData")
                    || !WorldgenMixins.unmodifiedIncludingAdditions(type)) return null;
            var listener = MethodHandles.filterReturnValue(lookup.unreflect(data),
                    lookup.unreflect(type.getMethod("getChangeListener")));
            return new Tracking(flags, listener.asType(MethodType.methodType(Object.class, ChunkSection.class)));
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            // No compatible flag API: the counter mixins must veto all bulk writes.
            return null;
        }
    }

    // Lithium adjusts exactly the flags in old ^ new. RANDOM_TICKING (including fluids)
    // is one of them: only the real setter may change it and its per-position index.
    public static boolean sameFlags(BlockState before, BlockState after) {
        if (TRACKING == null) return true;
        try {
            return (int) TRACKING.flags.invokeExact(before) == (int) TRACKING.flags.invokeExact(after);
        } catch (Throwable failure) {
            throw new IllegalStateException("Cannot read Lithium block flags", failure);
        }
    }

    // A registered listener observes even changes with equal flags. Never cache this across writes.
    public static boolean unobserved(ChunkSection section) {
        if (TRACKING == null) return true;
        try {
            return (Object) TRACKING.listener.invokeExact(section) == null;
        } catch (Throwable failure) {
            throw new IllegalStateException("Cannot read Lithium section listener", failure);
        }
    }
}
