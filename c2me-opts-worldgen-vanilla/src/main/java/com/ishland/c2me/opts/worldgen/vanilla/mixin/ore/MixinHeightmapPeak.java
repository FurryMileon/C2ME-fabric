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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.ore;

import com.ishland.c2me.opts.worldgen.vanilla.common.ore.HeightmapPeak;
import net.minecraft.world.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Heightmap.class, priority = 1000)
public abstract class MixinHeightmapPeak implements HeightmapPeak {
    @Shadow public abstract int get(int x, int z);

    @Unique private static final int c2me$UNKNOWN = Integer.MIN_VALUE;
    // Worldgen excludes writes while readers may independently cache the same maximum.
    @Unique private int c2me$highest = c2me$UNKNOWN;

    @Override
    public int c2me$highestColumn() {
        int highest = c2me$highest;
        if (highest == c2me$UNKNOWN) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) highest = Math.max(highest, get(x, z));
            }
            c2me$highest = highest;
        }
        return highest;
    }

    @Inject(method = {"set", "setTo"}, at = @At("HEAD"), require = 2)
    private void c2me$forgetHighest(CallbackInfo ci) {
        c2me$highest = c2me$UNKNOWN;
    }
}
