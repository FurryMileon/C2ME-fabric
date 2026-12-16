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

package com.ishland.c2me.opts.allocs.mixin.ore;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.longs.Long2ObjectFunction;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.ChunkSectionCache;
import net.minecraft.world.chunk.ChunkSection;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = ChunkSectionCache.class, priority = 1000)
public abstract class MixinBulkSectionAccess {
    @Shadow @Final @Mutable private Long2ObjectMap<ChunkSection> cache;
    @Shadow private ChunkSection cachedSection;
    @Shadow private long sectionPos;
    @Unique private boolean c2me$openingFirstSection;
    @Unique private static final boolean c2me$plainAccess = WorldgenMixins.unmodified(ChunkSectionCache.class);

    @WrapOperation(method = "<init>(Lnet/minecraft/world/WorldAccess;)V",
            at = @At(value = "NEW", target = "()Lit/unimi/dsi/fastutil/longs/Long2ObjectOpenHashMap;"),
            require = 1, allow = 1)
    private Long2ObjectOpenHashMap<ChunkSection> c2me$deferSectionMap(
            Operation<Long2ObjectOpenHashMap<ChunkSection>> original) {
        // OreFeature is the only vanilla caller. Leave subclass construction alone.
        return c2me$plainAccess && ((Object) this).getClass() == ChunkSectionCache.class ? null : original.call();
    }

    @WrapOperation(method = "getSection", at = @At(value = "INVOKE", target =
            "Lit/unimi/dsi/fastutil/longs/Long2ObjectMap;computeIfAbsent(JLit/unimi/dsi/fastutil/longs/Long2ObjectFunction;)Ljava/lang/Object;"),
            require = 1, allow = 1)
    private Object c2me$trackSection(Long2ObjectMap<ChunkSection> sections, long key,
                                    Long2ObjectFunction<ChunkSection> acquire, Operation<Object> original) {
        if (sections != null) return original.call(sections, key, acquire);
        if (this.cachedSection != null || this.c2me$openingFirstSection) {
            // Use vanilla's capacity and insert the inline entry first to preserve release order.
            sections = new Long2ObjectOpenHashMap<>();
            if (this.cachedSection != null) sections.put(this.sectionPos, this.cachedSection);
            this.cache = sections;
            return original.call(sections, key, acquire);
        }

        this.c2me$openingFirstSection = true;
        try {
            // Vanilla records the returned section in its last-section cache only after acquire succeeds.
            ChunkSection section = acquire.get(key);
            // If acquisition reentered this access, the inline slot now belongs to the table.
            if (this.cache != null) this.cache.put(key, section);
            return section;
        } finally {
            this.c2me$openingFirstSection = false;
        }
    }

    @ModifyExpressionValue(method = "close()V", at = @At(value = "FIELD", target =
            "Lnet/minecraft/world/ChunkSectionCache;cache:Lit/unimi/dsi/fastutil/longs/Long2ObjectMap;"),
            require = 1, allow = 1)
    private Long2ObjectMap<ChunkSection> c2me$releaseInlineSection(Long2ObjectMap<ChunkSection> sections) {
        if (sections != null) return sections;
        if (this.cachedSection != null) this.cachedSection.unlock();
        // Like vanilla, close releases entries without clearing the cache.
        return Long2ObjectMaps.emptyMap();
    }
}
