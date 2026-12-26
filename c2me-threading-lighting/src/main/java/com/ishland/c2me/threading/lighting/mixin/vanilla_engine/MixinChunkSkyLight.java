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
import com.ishland.c2me.threading.lighting.SkySources;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.light.ChunkSkyLight;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkSkyLight.class)
public abstract class MixinChunkSkyLight {
    @Shadow @Final private int minY;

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
