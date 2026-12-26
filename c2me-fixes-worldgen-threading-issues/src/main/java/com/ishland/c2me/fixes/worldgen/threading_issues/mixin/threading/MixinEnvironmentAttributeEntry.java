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

package com.ishland.c2me.fixes.worldgen.threading_issues.mixin.threading;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "net.minecraft.world.attribute.WorldEnvironmentAttributeAccess$Entry")
public abstract class MixinEnvironmentAttributeEntry {

    @Shadow
    private Object compute() {
        throw new AssertionError();
    }

    // get() reads the cached value twice. A world tick clearing it in between makes a worldgen thread return null,
    // which fails the chunk, for example when a structure asks for the moon phase while placing its entities.
    @ModifyReturnValue(method = "get", at = @At("RETURN"), require = 1)
    private Object c2me$computeWhenCleared(Object value) {
        return value != null ? value : this.compute();
    }

}
