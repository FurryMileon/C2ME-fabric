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

package com.ishland.c2me.rewrites.chunksystem.mixin;

import com.ishland.c2me.rewrites.chunksystem.common.LightWork;
import com.ishland.c2me.rewrites.chunksystem.common.ducks.ILightWorkProvider;
import net.minecraft.server.world.ServerLightingProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;

/**
 * Tracks which light tasks have finished, see {@link LightWork}.
 */
@Mixin(ServerLightingProvider.class)
public class MixinServerLightingProvider implements ILightWorkProvider {

    @Unique
    private final LightWork c2me$work = new LightWork();
    @Unique
    private final ArrayList<LightWork.Epoch> c2me$ran = new ArrayList<>(); // light thread only

    @Override
    public LightWork c2me$lightWork() {
        return this.c2me$work;
    }

    @ModifyVariable(method = "enqueue(IILjava/util/function/IntSupplier;Lnet/minecraft/server/world/ServerLightingProvider$Stage;Ljava/lang/Runnable;)V", at = @At("HEAD"), argsOnly = true)
    private Runnable c2me$countTask(Runnable task) {
        if (!LightWork.VANILLA) return task;
        return new LightWork.Task(task, this.c2me$work.submitted(), this.c2me$ran);
    }

    // Tasks run before the light updates of their batch are only finished here. A batch that threw is not: vanilla
    // runs it again, and its tasks are finished with the batch that gets through.
    @Inject(method = "runTasks", at = @At("RETURN"))
    private void c2me$finishTasks(CallbackInfo ci) {
        this.c2me$work.ran(this.c2me$ran);
        this.c2me$ran.clear();
    }

}
