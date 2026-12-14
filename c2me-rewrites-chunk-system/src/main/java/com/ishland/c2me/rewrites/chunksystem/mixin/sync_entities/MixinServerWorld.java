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

package com.ishland.c2me.rewrites.chunksystem.mixin.sync_entities;

import com.ishland.c2me.rewrites.chunksystem.common.ducks.IChunkSystemAccess;
import net.minecraft.server.world.ServerChunkManager;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerWorld.class)
public abstract class MixinServerWorld {

    @Shadow @Final private ServerChunkManager chunkManager;

    // Count the phase even on idle ticks. A promotion from within an entity callback
    // missed this pass; a promotion before the loop can still participate in it.
    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/world/ServerChunkManager;shouldResetIdleTimeout()Z"))
    private void beginEntityPass(CallbackInfo ci) {
        ((IChunkSystemAccess) chunkManager.chunkLoadingManager).c2me$getTheChunkSystem().beginEntityPass();
    }

    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/world/ServerEntityManager;tick()V", shift = At.Shift.AFTER))
    private void finishEntityPass(CallbackInfo ci) {
        ((IChunkSystemAccess) chunkManager.chunkLoadingManager).c2me$getTheChunkSystem().finishEntityPass();
    }
}
