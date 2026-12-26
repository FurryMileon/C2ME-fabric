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

import com.ishland.c2me.opts.worldgen.vanilla.common.sculk.WorldgenHooks;
import net.minecraft.block.entity.SculkSpreadManager;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.WorldAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

@Mixin(value = SculkSpreadManager.class, priority = 1000)
public abstract class MixinSculkCursors {
    @Shadow @Final private boolean worldGen;
    @Shadow private List<SculkSpreadManager.Cursor> cursors;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true, require = 0, expect = 0)
    private void c2me$tickCursors(WorldAccess level, BlockPos origin, Random random, boolean spread, CallbackInfo ci) {
        if (!worldGen || level == null || level.getClass() != ChunkRegion.class
                || ((Object) this).getClass() != SculkSpreadManager.class || !WorldgenHooks.VANILLA_EVENTS
                || cursors.getClass() != ArrayList.class || cursors.isEmpty()) return;
        // Check the exposed list first: custom cursors or positions could observe the omitted calls.
        for (int i = 0; i < cursors.size(); i++) {
            var cursor = cursors.get(i);
            if (cursor == null || cursor.getClass() != SculkSpreadManager.Cursor.class
                    || cursor.getPos() == null || cursor.getPos().getClass() != BlockPos.class) return;
        }

        // ChunkRegion drops the particle events and generation does not merge cursors.
        // Publish survivors only after all updates so callbacks still see the original list.
        var survivors = new ArrayList<SculkSpreadManager.Cursor>(cursors.size());
        for (var cursor : cursors) {
            var access = (ChargeCursorAccess) cursor;
            if (access.c2me$unreasonable(origin)) continue;
            cursor.spread(level, origin, random, (SculkSpreadManager) (Object) this, spread);
            if (access.c2me$charge() > 0) survivors.add(cursor);
        }
        cursors = survivors;
        ci.cancel();
    }
}
