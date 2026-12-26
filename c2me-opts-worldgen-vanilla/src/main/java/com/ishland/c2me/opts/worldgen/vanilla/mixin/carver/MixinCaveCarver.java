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
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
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
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

// The two hooks below make a survey run through every region of a start; without them it must not run at all.
@Mixin(value = CaveCarver.class, priority = 1000)
public abstract class MixinCaveCarver {
    @Unique private volatile CaveReach c2me$reach;

    @WrapMethod(method = "carve")
    private boolean c2me$skipUnreachedChunk(YOffset.Context context, Random random, ChunkPos chunkPos, ChunkPos source,
                                            Carvable mask, Operation<Boolean> original) {
        CaveReach reach = this.c2me$reach;
        if (reach == null) this.c2me$reach = reach = new CaveReach((CaveCarver) (Object) this);
        if (!reach.reaches(context, random, chunkPos, source, original)) return true;
        return original.call(context, random, chunkPos, source, mask);
    }

    // Vanilla gives up on a tunnel which can no longer come near the chunk; a survey follows it to its end.
    @ModifyExpressionValue(method = "carveTunnels", require = 1, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/gen/carver/Carver;canCarveBranch(Lnet/minecraft/util/math/ChunkPos;DDIIF)Z"))
    private boolean c2me$followWholeTunnel(boolean near, @Local(argsOnly = true) Carvable mask) {
        return near || mask instanceof CaveReach.Survey;
    }

    @WrapWithCondition(method = {"carveTunnels", "carveCave"}, require = 2, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/gen/carver/Carver;carveRegion(Lnet/minecraft/util/math/ChunkPos;DDDDDLnet/minecraft/world/gen/carver/Carvable;Lnet/minecraft/world/gen/carver/Carver$SkipPredicate;)V"))
    private boolean c2me$noteRegion(ChunkPos pos, double x, double y, double z, double width, double height,
                                    Carvable mask, Carver.SkipPredicate skipPredicate) {
        if (!(mask instanceof CaveReach.Survey survey)) return true;
        survey.note(x, z, width);
        return false;
    }
}
