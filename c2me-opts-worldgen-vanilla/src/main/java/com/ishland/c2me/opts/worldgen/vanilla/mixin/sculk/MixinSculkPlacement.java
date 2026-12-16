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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.sculk;

import com.ishland.c2me.opts.worldgen.general.common.region.RegionView;
import com.ishland.c2me.opts.worldgen.vanilla.common.sculk.WorldgenHooks;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SculkVeinBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockView;
import net.minecraft.world.ChunkRegion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SculkVeinBlock.SculkVeinGrowChecker.class, priority = 1000)
public abstract class MixinSculkPlacement {
    @Inject(method = "canGrow(Lnet/minecraft/world/BlockView;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/util/math/Direction;Lnet/minecraft/block/BlockState;)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void c2me$solidTarget(BlockView view, BlockPos source, BlockPos pos, Direction face, BlockState target,
                                   CallbackInfoReturnable<Boolean> cir) {
        if (!WorldgenHooks.PLAIN_READS || (target != Blocks.SCULK.getDefaultState()
                && target != Blocks.STONE.getDefaultState() && target != Blocks.DEEPSLATE.getDefaultState())) return;
        if (view == null || view.getClass() != ChunkRegion.class || source == null || source.getClass() != BlockPos.class
                || pos.getClass() != BlockPos.class || face == null || source.getManhattanDistance(pos) > 1) return;
        // Wrap-around can query a dynamic corner shape. The other spreads read a support
        // that is guaranteed available if it lies in the same, just-read, writable chunk.
        int x = (pos.getX() & 15) + face.getOffsetX();
        int z = (pos.getZ() & 15) + face.getOffsetZ();
        if ((x | z) >>> 4 == 0 && ((ChunkRegion) view).isWithinSafeArea(pos)
                && ((RegionView) view).c2me$plainProtoChunk(pos.getX() >> 4, pos.getZ() >> 4)
                && !target.isReplaceable() && !target.isAir()) cir.setReturnValue(false);
    }
}
