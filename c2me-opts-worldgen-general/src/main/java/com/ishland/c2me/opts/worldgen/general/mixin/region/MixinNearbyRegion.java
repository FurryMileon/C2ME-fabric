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

package com.ishland.c2me.opts.worldgen.general.mixin.region;

import com.ishland.c2me.opts.worldgen.general.common.region.NearbySections;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.chunk.Chunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ChunkRegion.class, priority = 1000)
public abstract class MixinNearbyRegion {
    @Shadow @Final private int centerX;
    @Shadow @Final private int centerZ;
    @Shadow @Final private int blockStateWriteRadius;
    @Unique private volatile NearbySections c2me$nearbySections;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void c2me$prepareNearbySections(CallbackInfo ci) {
        if (blockStateWriteRadius >= 1) {
            // The readzone lookup checks FEATURES after its foreign-mixin guard.
            c2me$nearbySections = NearbySections.create((ChunkRegion) (Object) this, centerX, centerZ);
        }
    }

    // Keep the region's diagnostics and dependency checks. Wrapping the final
    // invocation avoids materializing a cancellable callback on every block read.
    @WrapOperation(method = "getBlockState", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/chunk/Chunk;getBlockState(Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/block/BlockState;"),
            require = 0, expect = 0)
    private BlockState c2me$readNearby(Chunk chunk, BlockPos pos, Operation<BlockState> original) {
        NearbySections nearby = c2me$nearbySections;
        if (nearby != null) {
            BlockState hit = nearby.read(chunk, pos);
            if (hit != null) return hit;
        }
        return original.call(chunk, pos);
    }
}
