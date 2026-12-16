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

package com.ishland.c2me.opts.worldgen.general.common.cave;

import com.ishland.c2me.base.mixin.access.ICompositeNoiseSampler;
import net.minecraft.util.math.noise.CompositeNoiseSampler;
import net.minecraft.util.math.noise.PerlinNoiseSampler;

/** Read-only view over the game's immutable stack. The private array never escapes. */
public final class PerlinLayers {
    public interface Stack {
        PerlinLayers c2me$plainLayers();
    }

    private final CompositeNoiseSampler.Component[] layers;

    private PerlinLayers(CompositeNoiseSampler.Component[] layers) { this.layers = layers; }

    public static PerlinLayers inspect(Stack stack) {
        var layers = ((ICompositeNoiseSampler) stack).getComponents();
        if (layers.length > 256) return null;
        for (var layer : layers) {
            if (layer == null || layer.noise().getClass() != PerlinNoiseSampler.class
                    || !(Math.abs(layer.frequency()) <= 0x1p16) || !(Math.abs(layer.amplitude()) <= 0x1p16f)) return null;
        }
        return new PerlinLayers(layers);
    }

    public int size() { return layers.length; }
    public CompositeNoiseSampler.Component get(int i) { return layers[i]; }
}
