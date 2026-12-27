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

import com.ishland.c2me.base.common.theinterface.INativeSampleBuffer;
import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.base.mixin.access.ICompositeNoiseSampler;
import net.minecraft.SharedConstants;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.noise.CompositeNoiseSampler;
import net.minecraft.util.math.noise.LatticedNoiseSampler;
import net.minecraft.util.math.noise.LegacyPerlinNoiseSampler;
import net.minecraft.util.math.noise.PerlinNoiseSampler;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.densityfunction.NoiseDensityFunction;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;

/** Read-only view over the game's immutable stack. The private array never escapes. */
public final class PerlinLayers {
    private static final Class<?> PLAIN_PERLIN = plainPerlin();

    private static Class<?> plainPerlin() {
        if (SharedConstants.DEBUG_ENABLE_FARLANDS) return null;
        try {
            Class<?> perlin = CompositeNoiseSampler.MultiPerlin.class;
            Class<?> layer = CompositeNoiseSampler.Component.class;
            Class<?> gradient = LatticedNoiseSampler.LatticePointDirection.class;
            // MathHelper is large and mods speed up parts of it that noise does not use.
            return WorldgenMixins.unmodified(MathHelper.class, "floor", "lerp", "lerp2", "lerp3", "perlinFade",
                    "perlinFadeDerivative", "floorDiv", "isMultipleOf")
                    & WorldgenMixins.unmodified(NoiseDensityFunction.UnshiftedSampler.class, CompositeNoiseSampler.class,
                    CompositeNoiseSampler.Builder.class, perlin, layer, PerlinNoiseSampler.class,
                    LatticedNoiseSampler.class, gradient, SamplingRegion.class, SampleBuffer.class,
                    PooledSampleBuffer.class) ? perlin : null;
        } catch (LinkageError unavailable) {
            return null;
        }
    }

    public interface Stack {
        PerlinLayers c2me$plainLayers();
    }

    private final CompositeNoiseSampler.Component[] layers;

    private PerlinLayers(CompositeNoiseSampler.Component[] layers) { this.layers = layers; }

    public static boolean stock(Object sampler) {
        return sampler != null && sampler.getClass() == PLAIN_PERLIN;
    }

    public static PerlinLayers inspect(Stack stack) {
        // This hook also runs in subclass constructors. An override may not be a
        // sum of the inherited components, even when every octave is vanilla.
        if (!stock(stack)) return null;
        var layers = ((ICompositeNoiseSampler) stack).getComponents();
        return plain(layers, PerlinNoiseSampler.class) ? new PerlinLayers(layers) : null;
    }

    public static boolean completeLegacy(Object source) {
        // PerlinLattice.canMask may elide arbitrary blend operands on Java.
        // Only the native-buffer path always evaluates the entire legacy stack.
        if (PLAIN_PERLIN == null || source == null || source.getClass() != CompositeNoiseSampler.MultiLegacyPerlin.class
                || !INativeSampleBuffer.class.isAssignableFrom(SampleBuffer.class)
                || !WorldgenMixins.unmodified(CompositeNoiseSampler.MultiLegacyPerlin.class, LegacyPerlinNoiseSampler.class)) {
            return false;
        }
        var layers = ((ICompositeNoiseSampler) source).getComponents();
        return layers.length > 0 && plain(layers, LegacyPerlinNoiseSampler.class);
    }

    private static boolean plain(CompositeNoiseSampler.Component[] layers, Class<?> octave) {
        if (layers.length > 256) return false;
        for (var layer : layers) {
            if (layer == null || layer.noise().getClass() != octave
                    || !(Math.abs(layer.frequency()) <= 0x1p16) || !(Math.abs(layer.amplitude()) <= 0x1p16f)) return false;
        }
        return true;
    }

    public int size() { return layers.length; }
    public CompositeNoiseSampler.Component get(int i) { return layers[i]; }
}
