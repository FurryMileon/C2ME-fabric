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

package com.ishland.c2me.opts.worldgen.general.mixin.cave;

import com.ishland.c2me.opts.worldgen.general.common.cave.PerlinLayers;
import net.minecraft.util.math.noise.CompositeNoiseSampler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CompositeNoiseSampler.MultiPerlin.class, priority = 1000)
public abstract class MixinPerlinStack implements PerlinLayers.Stack {
    @Unique private PerlinLayers c2me$plainLayers;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void c2me$checkLayers(CallbackInfo ci) {
        c2me$plainLayers = PerlinLayers.inspect(this);
    }

    @Override public PerlinLayers c2me$plainLayers() { return c2me$plainLayers; }
}
