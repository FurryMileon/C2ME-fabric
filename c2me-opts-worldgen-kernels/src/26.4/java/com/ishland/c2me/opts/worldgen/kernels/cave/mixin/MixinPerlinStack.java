// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.cave.mixin;

import com.ishland.c2me.opts.worldgen.kernels.cave.PerlinLayers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.world.level.levelgen.synth.NoiseStack$Perlin", remap = false)
public abstract class MixinPerlinStack implements PerlinLayers.Stack {
    @Unique private PerlinLayers c2me$plainLayers;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void c2me$checkLayers(CallbackInfo ci) {
        c2me$plainLayers = PerlinLayers.inspect(this);
    }

    @Override public PerlinLayers c2me$plainLayers() { return c2me$plainLayers; }
}
