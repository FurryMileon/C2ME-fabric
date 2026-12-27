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

package com.ishland.c2me.rewrites.chunksystem.mixin.fixes;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.chunk.ChunkNibbleArray;
import net.minecraft.world.chunk.ChunkProvider;
import net.minecraft.world.chunk.light.BlockLightStorage;
import net.minecraft.world.chunk.light.LightStorage;
import net.minecraft.world.chunk.light.SkyLightStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightStorage.class)
public abstract class MixinLightStorage {

    @Shadow @Final protected ChunkProvider chunkProvider;
    @Shadow @Final protected Long2ByteMap sectionPropagations;
    @Shadow protected abstract boolean isSectionInEnabledColumn(long sectionPos);
    @Shadow private void queueForRemoval(long sectionPos) { throw new AssertionError(); }

    // OverwrittenTargets omits the entire mixin for replaced injection sites. Other hooks can leave
    // the sites intact but still need to observe every propagation change, including the last removal.
    @Unique private static final boolean c2me$vanillaPadding =
            WorldgenMixins.unmodified(BlockLightStorage.class, "setSectionStatus", "setSectionPropagation",
                    "enqueueSectionData", "queueForUpdate", "queueForRemoval", "isSectionInEnabledColumn")
            && WorldgenMixins.unmodified(SkyLightStorage.class, "setSectionStatus", "setSectionPropagation",
                    "enqueueSectionData", "queueForUpdate", "queueForRemoval", "isSectionInEnabledColumn");
    @Unique private final LongOpenHashSet c2me$padding = c2me$vanillaPadding ? new LongOpenHashSet() : null;

    // updateChunkStatus disables a column before marking its sections empty. When this drops the last
    // neighbour of an enabled column's padding, keep the layer in place until that column saves too.
    // A block change in an enabled column must still remove empty sections as usual.
    @WrapWithCondition(method = "setSectionStatus", at = @At(value = "INVOKE", ordinal = 1, target =
            "Lnet/minecraft/world/chunk/light/LightStorage;setSectionPropagation(JB)V"))
    private boolean c2me$keepPadding(LightStorage<?> storage, long section, byte flags, long source, boolean notReady) {
        if (flags != 0 || this.c2me$padding == null || !this.isSectionInEnabledColumn(section) || this.isSectionInEnabledColumn(source)
                || !(this.chunkProvider.getWorld() instanceof ServerWorld)) return true;
        this.sectionPropagations.remove(section);
        this.c2me$padding.add(section);
        return false;
    }

    // A neighbour came back: resume using the existing layer rather than creating an empty one.
    @WrapWithCondition(method = "setSectionPropagation", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/chunk/light/LightStorage;queueForUpdate(J)V"))
    private boolean c2me$reusePadding(LightStorage<?> storage, long section) {
        return this.c2me$padding == null || !this.c2me$padding.remove(section);
    }

    // updateChunkStatus clears queued data for every section, including the top and bottom padding.
    @Inject(method = "enqueueSectionData", at = @At("HEAD"))
    private void c2me$releasePadding(long section, ChunkNibbleArray data, CallbackInfo ci) {
        if (data == null && this.c2me$padding != null && this.c2me$padding.remove(section)) this.queueForRemoval(section);
    }
}
