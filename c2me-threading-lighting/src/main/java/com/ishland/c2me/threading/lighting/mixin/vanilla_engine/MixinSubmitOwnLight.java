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

import com.ishland.c2me.threading.lighting.EngineSplit;
import com.ishland.c2me.threading.lighting.LightPaths;
import com.ishland.c2me.threading.lighting.own.OwnLight;
import com.ishland.c2me.threading.lighting.own.OwnLightRequests;
import com.ishland.c2me.threading.lighting.own.OwnLightSource;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.world.ServerLightingProvider;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.light.LightingProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Works out a chunk's own light on the thread that asks for it to be lit, see {@link OwnLight}.
 */
@Mixin(ServerLightingProvider.class)
public abstract class MixinSubmitOwnLight extends LightingProvider implements OwnLightSource {
    @Unique private final OwnLightRequests c2me$requests = new OwnLightRequests();

    private MixinSubmitOwnLight() {
        super(null, false, false);
    }

    // The first task light() queues is the one that lights the chunk.
    @ModifyArg(method = "light", at = @At(value = "INVOKE", ordinal = 0, target =
            "Lnet/minecraft/server/world/ServerLightingProvider;enqueue(IILnet/minecraft/server/world/ServerLightingProvider$Stage;Ljava/lang/Runnable;)V"),
            index = 3)
    private Runnable c2me$prepareOwnLight(Runnable task, @Local(argsOnly = true) Chunk chunk,
                                          @Local(argsOnly = true) boolean excludeBlocks) {
        if (excludeBlocks || !LightPaths.OWN_LIGHT || this.blockLightProvider == null
                || ((EngineSplit.Engine) this.blockLightProvider).c2me$wrapsVertically() || !this.c2me$requests.reserve()) {
            return task;
        }
        OwnLight own = null;
        try {
            own = OwnLight.of(((EngineSplit.Engine) this.blockLightProvider).c2me$chunks(), chunk.getPos(),
                    chunk.getBottomSectionCoord(), chunk.getTopSectionCoord(), this.skyLightProvider != null);
        } finally {
            if (own == null) this.c2me$requests.unreserve();
        }
        return own == null ? task : this.c2me$requests.carry(own, task);
    }

    @Override
    public OwnLight c2me$takeOwnLight(ChunkPos pos) {
        return this.c2me$requests.take(pos);
    }
}
