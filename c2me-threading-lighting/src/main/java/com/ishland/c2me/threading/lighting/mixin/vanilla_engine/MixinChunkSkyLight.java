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

import com.ishland.c2me.base.common.util.ContentVersion;
import com.ishland.c2me.threading.lighting.LightPaths;
import com.ishland.c2me.threading.lighting.SkySources;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.light.ChunkSkyLight;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

@Mixin(ChunkSkyLight.class)
public abstract class MixinChunkSkyLight implements ContentVersion {
    @Shadow @Final private int minY;

    // Writes of the source heights, odd while one is under way, see ContentVersion.
    @Unique private int c2me$version;
    @Unique private int c2me$before;
    @Unique private int c2me$writes;

    // Ordered accesses of the two counters; the rest is published by the version.
    @Unique private static final VarHandle C2ME$VERSION;
    @Unique private static final VarHandle C2ME$WRITES;

    static {
        try {
            C2ME$VERSION = MethodHandles.lookup().findVarHandle(ChunkSkyLight.class, "c2me$version", int.class);
            C2ME$WRITES = MethodHandles.lookup().findVarHandle(ChunkSkyLight.class, "c2me$writes", int.class);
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
        C2ME$VERSION.setRelease(this, changed == NOTHING ? this.c2me$before : (this.c2me$before | 1) + 1);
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

    @Inject(method = {"set(II)V", "fill(I)V"}, at = @At("HEAD"))
    private void c2me$beginHeight(CallbackInfo ci) {
        this.c2me$beginWrite();
    }

    @Inject(method = {"set(II)V", "fill(I)V"}, at = @At("RETURN"))
    private void c2me$endHeight(CallbackInfo ci) {
        this.c2me$endWrite(EVERYWHERE);
    }

    @Shadow private void set(int index, int y) {
        throw new AssertionError();
    }

    @Inject(method = "refreshSurfaceY", at = @At("HEAD"), cancellable = true)
    private void c2me$refreshBySection(Chunk chunk, CallbackInfo ci) {
        if (!LightPaths.SKY_SOURCES) return;
        final int[] surface = SkySources.find(chunk, this.minY);
        if (surface == null) return;
        for (int column = 0; column < 256; column++) this.set(column, surface[column]);
        ci.cancel();
    }
}
