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

import com.ishland.c2me.threading.lighting.own.OwnLight;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.world.HeightLimitView;
import net.minecraft.world.chunk.ChunkNibbleArray;
import net.minecraft.world.chunk.ChunkProvider;
import net.minecraft.world.chunk.ChunkToNibbleArrayMap;
import net.minecraft.world.chunk.light.LightStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;

/**
 * Takes the maximum of a section's light and worked out light, with the effects writing each block through
 * {@code set} would have had: a writable layer on the first raise and a notification for every section next
 * to a raised block.
 */
@Mixin(LightStorage.class)
public abstract class MixinLightStorage implements OwnLight.Engine {
    @Shadow @Final protected ChunkToNibbleArrayMap<?> storage;
    @Shadow @Final protected LongSet dirtySections;
    @Shadow @Final protected LongSet notifySections;
    @Shadow @Final protected ChunkProvider chunkProvider;
    @Shadow @Final protected Long2ObjectMap<ChunkNibbleArray> queuedSections;

    @Shadow protected abstract ChunkNibbleArray getLightSection(long sectionPos, boolean cached);

    @Shadow protected abstract boolean isSectionInEnabledColumn(long sectionPos);

    // Sixteen nibbles of a layer at a time, one row of blocks along x.
    @Unique private static final VarHandle ROW = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);
    @Unique private static final long NIBBLE = 0x1111111111111111L;
    @Unique private static final long LOW = 0x0F0F0F0F0F0F0F0FL;

    // Columns that were given stored light or lost a section. Their light, and what borders it, may not have
    // been spread as far as it reaches. One is forgotten once no light is left in it or around it: light that
    // comes back from storage marks it again, and light computed anew has nothing old to meet.
    @Unique private LongOpenHashSet c2me$suspect;
    @Unique private int c2me$forgetAt = 4096; // size at which to look for columns to forget

    @Unique
    private void c2me$distrust(long section) {
        if (this.c2me$suspect == null) this.c2me$suspect = new LongOpenHashSet();
        final long column = ChunkSectionPos.withZeroY(section);
        if (!this.c2me$suspect.add(column) || this.c2me$suspect.size() < this.c2me$forgetAt) return;
        final HeightLimitView world = (HeightLimitView) this.chunkProvider.getWorld();
        for (LongIterator columns = this.c2me$suspect.iterator(); columns.hasNext(); ) {
            final long other = columns.nextLong();
            // Data being stored for the added column is not there yet.
            if (other != column && !this.c2me$hasLightAround(other, world)) columns.remove();
        }
        // Each look costs as much as what was added since the one before.
        this.c2me$forgetAt = Math.max(4096, 2 * this.c2me$suspect.size());
    }

    // Whether the column or a neighbor has a section of light, installed or waiting.
    @Unique
    private boolean c2me$hasLightAround(long column, HeightLimitView world) {
        final int centerX = ChunkSectionPos.unpackX(column);
        final int centerZ = ChunkSectionPos.unpackZ(column);
        for (int x = centerX - 1; x <= centerX + 1; x++) {
            for (int z = centerZ - 1; z <= centerZ + 1; z++) {
                for (int y = world.getBottomSectionCoord() - 1; y <= world.getTopSectionCoord() + 1; y++) {
                    final long section = ChunkSectionPos.asLong(x, y, z);
                    if (this.queuedSections.containsKey(section) || this.getLightSection(section, true) != null) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @Inject(method = "enqueueSectionData", at = @At("HEAD"))
    private void c2me$noteStored(long section, ChunkNibbleArray data, CallbackInfo ci) {
        if (data != null) this.c2me$distrust(section);
    }

    // Vanilla drops a section's light, or keeps it aside, only after queueing it here.
    @Inject(method = "queueForRemoval", at = @At("HEAD"))
    private void c2me$noteRemoved(long section, CallbackInfo ci) {
        this.c2me$distrust(section);
    }

    // Columns whose sky sources were propagated since they were last enabled.
    @Unique private LongOpenHashSet c2me$sourced;

    @Override
    public void c2me$noteSources(long column) {
        if (this.c2me$sourced == null) this.c2me$sourced = new LongOpenHashSet();
        this.c2me$sourced.add(column);
    }

    @Inject(method = "setColumnEnabled", at = @At("HEAD"))
    private void c2me$forgetSources(long column, boolean enabled, CallbackInfo ci) {
        if (!enabled && this.c2me$sourced != null) this.c2me$sourced.remove(column);
    }

    @Override
    public boolean c2me$isLitWithoutSources(long column) {
        return this.isSectionInEnabledColumn(column) && (this.c2me$sourced == null || !this.c2me$sourced.contains(column));
    }

    @Override
    public boolean c2me$isSuspect(long column) {
        return this.c2me$suspect != null && this.c2me$suspect.contains(column);
    }

    @Override
    public boolean c2me$hasLayer(long section) {
        return this.getLightSection(section, true) != null;
    }

    @Override
    public boolean c2me$isColumnLit(long column) {
        return this.isSectionInEnabledColumn(column);
    }

    @Override
    public void c2me$raise(long section, long[] planes) {
        ChunkNibbleArray layer = this.getLightSection(section, true);
        final long fill = layer.isArrayUninitialized() ? layer.get(0, 0, 0) * NIBBLE : 0;
        byte[] bytes = layer.isArrayUninitialized() ? null : layer.asByteArray();
        boolean writable = false;
        // Raised blocks' x, as bits, gathered over rows: by whether y is any, 0 or 15, and z likewise.
        final int[] raised = new int[9];
        for (int word = 0; word < 64; word++) {
            final long any = planes[word] | planes[64 + word] | planes[128 + word] | planes[192 + word];
            if (any == 0) continue;
            for (int shift = 0; shift < 64; shift += 16) {
                if ((any >>> shift & 0xFFFF) == 0) continue;
                final int row = word << 2 | shift >>> 4;
                final long levels = Long.expand(planes[word] >>> shift, NIBBLE)
                        | Long.expand(planes[64 + word] >>> shift, NIBBLE << 1)
                        | Long.expand(planes[128 + word] >>> shift, NIBBLE << 2)
                        | Long.expand(planes[192 + word] >>> shift, NIBBLE << 3);
                final long old = bytes == null ? fill : (long) ROW.get(bytes, row << 3);
                final long highest = c2me$max(old & LOW, levels & LOW)
                        | c2me$max(old >>> 4 & LOW, levels >>> 4 & LOW) << 4;
                if (highest == old) continue;
                if (!writable) {
                    writable = true;
                    layer = this.dirtySections.add(section) ? this.storage.replaceWithCopy(section)
                            : this.getLightSection(section, true);
                    bytes = layer.asByteArray();
                }
                ROW.set(bytes, row << 3, highest);
                long changed = highest ^ old;
                changed |= changed >>> 1;
                changed |= changed >>> 2;
                final int xs = (int) Long.compress(changed, NIBBLE);
                final int y = row >>> 4;
                final int z = row & 15;
                raised[0] |= xs;
                if (z == 0) raised[1] |= xs;
                if (z == 15) raised[2] |= xs;
                if (y == 0 || y == 15) {
                    final int at = y == 0 ? 3 : 6;
                    raised[at] |= xs;
                    if (z == 0) raised[at + 1] |= xs;
                    if (z == 15) raised[at + 2] |= xs;
                }
            }
        }
        if (!writable) return;
        final int x = ChunkSectionPos.unpackX(section);
        final int y = ChunkSectionPos.unpackY(section);
        final int z = ChunkSectionPos.unpackZ(section);
        for (int dy = -1; dy <= 1; dy++) {
            for (int dz = -1; dz <= 1; dz++) {
                final int xs = raised[(dy < 0 ? 1 : dy > 0 ? 2 : 0) * 3 + (dz < 0 ? 1 : dz > 0 ? 2 : 0)];
                if ((xs & 1) != 0) this.notifySections.add(ChunkSectionPos.asLong(x - 1, y + dy, z + dz));
                if (xs != 0) this.notifySections.add(ChunkSectionPos.asLong(x, y + dy, z + dz));
                if ((xs & 0x8000) != 0) this.notifySections.add(ChunkSectionPos.asLong(x + 1, y + dy, z + dz));
            }
        }
    }

    // Per byte, of values up to 15.
    @Unique
    private static long c2me$max(long a, long b) {
        final long notLess = ((a | 0x1010101010101010L) - b) >>> 4 & 0x0101010101010101L;
        final long mask = notLess * 0x0F;
        return a & mask | b & ~mask;
    }
}
