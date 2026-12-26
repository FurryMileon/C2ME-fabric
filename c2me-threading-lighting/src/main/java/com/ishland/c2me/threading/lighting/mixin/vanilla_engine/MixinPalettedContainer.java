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
 */

package com.ishland.c2me.threading.lighting.mixin.vanilla_engine;

import com.ishland.c2me.base.common.util.ContentVersion;
import com.ishland.c2me.threading.lighting.own.CachedTraits;
import net.minecraft.block.BlockState;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.light.ChunkLightProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

/**
 * Counts the writes of every container, whichever way they come, see {@link ContentVersion}. A write that
 * throws leaves the version odd, so nothing read from it is trusted until the next one that changes light.
 */
@Mixin(PalettedContainer.class)
public class MixinPalettedContainer implements ContentVersion, CachedTraits {
    @Unique private int c2me$version;
    @Unique private int c2me$before;
    @Unique private int c2me$writes;
    @Unique private boolean c2me$nextFillHarmless;
    @Unique private boolean c2me$fillHarmless;
    // The version of the latest write in each cell, and of the latest that did not say where it was.
    @Unique private int[] c2me$cellChanged;
    @Unique private int c2me$everywhereChanged;
    // Holds an immutable record, so threads may replace it without ordering.
    @Unique private Object c2me$lightTraits;

    // Ordered accesses of the two counters; the rest is published by the version.
    @Unique private static final VarHandle C2ME$VERSION;
    @Unique private static final VarHandle C2ME$WRITES;

    static {
        try {
            C2ME$VERSION = MethodHandles.lookup().findVarHandle(PalettedContainer.class, "c2me$version", int.class);
            C2ME$WRITES = MethodHandles.lookup().findVarHandle(PalettedContainer.class, "c2me$writes", int.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @Override
    public void c2me$beginWrite() {
        C2ME$WRITES.setOpaque(this, this.c2me$writes + 1);
        this.c2me$before = this.c2me$version;
        C2ME$VERSION.setOpaque(this, this.c2me$before | 1);
        VarHandle.storeStoreFence();
    }

    @Override
    public void c2me$endWrite(int changed) {
        // A write before this one never ended: what it wrote is not known.
        if ((this.c2me$before & 1) != 0) changed = EVERYWHERE;
        final int after = (this.c2me$before | 1) + 1;
        // Positions matter to readers only: nothing is kept for a section light has not read.
        if (changed >= 0 && (this.c2me$cellChanged != null || this.c2me$lightTraits != null)) {
            if (this.c2me$cellChanged == null) this.c2me$cellChanged = new int[64];
            this.c2me$cellChanged[changed >>> 10 << 4 | (changed >>> 6 & 3) << 2 | changed >>> 2 & 3] = after;
        } else if (changed != NOTHING) {
            this.c2me$everywhereChanged = after;
        }
        C2ME$VERSION.setRelease(this, changed == NOTHING ? this.c2me$before : after);
    }

    @Override
    public void c2me$expectHarmlessFill() {
        this.c2me$nextFillHarmless = true;
    }

    @Override
    public long c2me$changedCells(int version) {
        if (this.c2me$everywhereChanged - version > 0) return -1L;
        final int[] changed = this.c2me$cellChanged;
        long cells = 0;
        if (changed != null) {
            for (int cell = 0; cell < 64; cell++) {
                if (changed[cell] - version > 0) cells |= 1L << cell;
            }
        }
        return cells;
    }

    @Override
    public int c2me$version() {
        return (int) C2ME$VERSION.getAcquire(this);
    }

    @Override
    public boolean c2me$isUnchanged(int version) {
        VarHandle.acquireFence();
        return (version & 1) == 0 && (int) C2ME$VERSION.getOpaque(this) == version;
    }

    @Override
    public int c2me$writes() {
        VarHandle.acquireFence();
        return (int) C2ME$WRITES.getOpaque(this);
    }

    @Override
    public Object c2me$lightTraits() {
        return this.c2me$lightTraits;
    }

    @Override
    public void c2me$lightTraits(Object traits) {
        this.c2me$lightTraits = traits;
    }

    @Inject(method = "swap(ILjava/lang/Object;)Ljava/lang/Object;", at = @At("HEAD"))
    private void c2me$beginSwap(CallbackInfoReturnable<Object> cir) {
        this.c2me$beginWrite();
    }

    // Most writes of generation swap one full block without light for another, ore for stone.
    @Inject(method = "swap(ILjava/lang/Object;)Ljava/lang/Object;", at = @At("RETURN"))
    private void c2me$endSwap(int index, Object value, CallbackInfoReturnable<Object> cir) {
        this.c2me$endWrite(cir.getReturnValue() instanceof BlockState old && value instanceof BlockState state
                && !ChunkLightProvider.needsLightUpdate(old, state) ? NOTHING : index);
    }

    @Inject(method = {"setInternal", "readPacket"}, at = @At("HEAD"))
    private void c2me$begin(CallbackInfo ci) {
        this.c2me$beginWrite();
    }

    @Inject(method = {"setInternal", "readPacket"}, at = @At("RETURN"))
    private void c2me$end(CallbackInfo ci) {
        this.c2me$endWrite(EVERYWHERE);
    }

    // The vein writer says beforehand that it fills over states that light like the new one.
    @Inject(method = "fillUnsafe", at = @At("HEAD"))
    private void c2me$beginFill(CallbackInfo ci) {
        this.c2me$fillHarmless = this.c2me$nextFillHarmless;
        this.c2me$nextFillHarmless = false;
        this.c2me$beginWrite();
    }

    @Inject(method = "fillUnsafe", at = @At("RETURN"))
    private void c2me$endFill(CallbackInfo ci) {
        this.c2me$endWrite(this.c2me$fillHarmless ? NOTHING : EVERYWHERE);
    }
}
