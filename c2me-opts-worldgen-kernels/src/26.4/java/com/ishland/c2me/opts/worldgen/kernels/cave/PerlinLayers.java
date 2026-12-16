// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.cave;

import net.minecraft.world.level.levelgen.synth.Noise;
import net.minecraft.world.level.levelgen.synth.NoiseStack;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

/** Read-only view over the game's immutable stack. The private array never escapes. */
public final class PerlinLayers {
    public interface Layer {
        Noise noise();
        double frequency();
        float amplitude();
    }
    public interface Stack {
        PerlinLayers c2me$plainLayers();
    }

    // NoiseStack.Layer is protected. Its fields are available through the record accessors.
    private static final VarHandle LAYERS;
    static {
        try {
            LAYERS = MethodHandles.privateLookupIn(NoiseStack.class, MethodHandles.lookup())
                    .unreflectVarHandle(NoiseStack.class.getDeclaredField("layers"));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private final Object[] layers;

    private PerlinLayers(Object[] layers) { this.layers = layers; }

    public static PerlinLayers inspect(Stack stack) {
        Object[] layers = (Object[]) LAYERS.get(stack);
        if (layers.length > 256) return null;
        for (Object entry : layers) {
            if (!(entry instanceof Layer layer) || layer.noise().getClass() != PerlinNoise.class
                    || !(Math.abs(layer.frequency()) <= 0x1p16) || !(Math.abs(layer.amplitude()) <= 0x1p16f)) return null;
        }
        return new PerlinLayers(layers);
    }

    public int size() { return layers.length; }
    public Layer get(int i) { return (Layer) layers[i]; }
}
