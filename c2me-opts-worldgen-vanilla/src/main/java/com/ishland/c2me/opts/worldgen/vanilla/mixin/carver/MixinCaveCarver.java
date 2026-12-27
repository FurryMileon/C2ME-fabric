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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.carver;

import com.ishland.c2me.opts.worldgen.vanilla.common.carver.CaveReach;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.gen.YOffset;
import net.minecraft.world.gen.carver.Carvable;
import net.minecraft.world.gen.carver.Carver;
import net.minecraft.world.gen.carver.CaveCarver;
import net.minecraft.world.gen.carver.RavineCarver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// A survey needs every branch test and every region of a start. Without the hooks below it must not run.
@Mixin(value = {CaveCarver.class, RavineCarver.class}, priority = 1000)
public abstract class MixinCaveCarver {
    @Unique private volatile CaveReach c2me$reach;

    @WrapMethod(method = "carve")
    private boolean c2me$replayStart(YOffset.Context context, Random random, ChunkPos chunkPos, ChunkPos source,
                                      Carvable mask, Operation<Boolean> original) {
        CaveReach reach = this.c2me$reach;
        if (reach == null) this.c2me$reach = reach = new CaveReach((Carver) (Object) this);
        return reach.replay(context, random, chunkPos, source, mask, original)
                || original.call(context, random, chunkPos, source, mask);
    }

    @Inject(method = {"carveTunnels", "carveRavine"}, at = @At("HEAD"), require = 1)
    private void c2me$startTunnel(CallbackInfo ci, @Local(argsOnly = true) Carvable mask) {
        if (mask instanceof CaveReach.Survey survey) survey.enter();
    }

    @Inject(method = {"carveTunnels", "carveRavine"}, at = @At("RETURN"), require = 1)
    private void c2me$endTunnel(CallbackInfo ci, @Local(argsOnly = true) Carvable mask) {
        if (mask instanceof CaveReach.Survey survey) survey.leave();
    }

    @WrapOperation(method = {"carveTunnels", "carveRavine"}, require = 1, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/gen/carver/Carver;canCarveBranch(Lnet/minecraft/util/math/ChunkPos;DDIIF)Z"))
    private boolean c2me$followWholeTunnel(ChunkPos pos, double x, double z, int step, int length, float width,
                                          Operation<Boolean> original, @Local(argsOnly = true) Carvable mask) {
        if (!(mask instanceof CaveReach.Survey survey)) return original.call(pos, x, z, step, length, width);
        survey.branch(step, length, width);
        return true;
    }

    @WrapWithCondition(method = {"carveTunnels", "carveCave", "carveRavine"}, require = 1, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/gen/carver/Carver;carveRegion(Lnet/minecraft/util/math/ChunkPos;DDDDDLnet/minecraft/world/gen/carver/Carvable;Lnet/minecraft/world/gen/carver/Carver$SkipPredicate;)V"))
    private boolean c2me$noteRegion(ChunkPos pos, double x, double y, double z, double width, double height,
                                    Carvable mask, Carver.SkipPredicate skipPredicate) {
        if (!(mask instanceof CaveReach.Survey survey)) return true;
        survey.note(x, y, z, width, height, skipPredicate);
        return false;
    }
}
