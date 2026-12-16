// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.cave.mixin;

import com.ishland.c2me.opts.worldgen.kernels.cave.PerlinLayers;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "net.minecraft.world.level.levelgen.synth.NoiseStack$Layer", remap = false)
public abstract class MixinNoiseLayer implements PerlinLayers.Layer {
}
