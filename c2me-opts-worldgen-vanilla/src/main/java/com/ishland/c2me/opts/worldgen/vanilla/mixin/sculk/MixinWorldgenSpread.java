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

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.vanilla.common.sculk.VeinSpread;
import net.minecraft.block.BlockState;
import net.minecraft.block.MultifaceGrower;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.WorldAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = MultifaceGrower.class, priority = 1000)
public abstract class MixinWorldgenSpread {
    @Shadow @Final private MultifaceGrower.GrowChecker growChecker;
    @Unique private static final Direction[] c2me$spreadOrder = Direction.stream().toArray(Direction[]::new);
    // Both replacements take over the whole method and its stream pipeline.
    @Unique private static final boolean c2me$plainSpread =
            WorldgenMixins.unmodified(MultifaceGrower.class, "grow")
            & WorldgenMixins.unmodified(Direction.class, "stream");

    @Inject(method = "grow(Lnet/minecraft/block/BlockState;Lnet/minecraft/world/WorldAccess;Lnet/minecraft/util/math/BlockPos;Z)J", at = @At("HEAD"), cancellable = true)
    private void c2me$iterateFaces(BlockState state, WorldAccess level, BlockPos pos, boolean postProcess,
                                   CallbackInfoReturnable<Long> cir) {
        if (!c2me$plainSpread || level.getClass() != ChunkRegion.class
                || ((Object) this).getClass() != MultifaceGrower.class) return;
        var spreader = (MultifaceGrower) (Object) this;
        long placed = 0;
        ChunkRegion region = (ChunkRegion) level;
        if (state.getClass() == BlockState.class && VeinSpread.supported(spreader, region, pos)) {
            cir.setReturnValue(VeinSpread.spread(spreader, region, pos, state, postProcess));
            return;
        }
        for (Direction face : c2me$spreadOrder) {
            if (!growChecker.canGrow(state, face)) continue;
            for (Direction toward : c2me$spreadOrder) {
                if (spreader.grow(state, level, pos, face, toward, postProcess).isPresent()) ++placed;
            }
        }
        cir.setReturnValue(placed);
    }
}
