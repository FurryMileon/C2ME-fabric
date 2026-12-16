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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.structure_weight_sampler;

import com.ishland.c2me.opts.worldgen.vanilla.common.structure_weight_sampler.StructureSupport;
import net.minecraft.structure.JigsawJunction;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.StructureWeightSampler;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.SamplingContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(value = StructureWeightSampler.class, priority = 1000)
public abstract class MixinBeardifier {
    @Shadow @Final private List<StructureWeightSampler.Piece> pieces;
    @Shadow @Final private List<JigsawJunction> junctions;
    @Shadow @Final private BlockBox boundingBox;

    // At this point the game has cleared the destination and checked intersection.
    @Inject(method = "fill", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/util/math/BlockBox;getMinX()I", ordinal = 0), cancellable = true)
    private void c2me$accumulateSupports(SamplingContext context, SampleBuffer output, SamplingRegion volume, CallbackInfo ci) {
        if (((Object) this).getClass() == StructureWeightSampler.class
                && StructureSupport.fill(output, volume, boundingBox, pieces, junctions)) ci.cancel();
    }
}
