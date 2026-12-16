// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.ridges.mixin;

import com.ishland.c2me.opts.worldgen.kernels.ridges.RidgeProgram;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "net.minecraft.world.level.levelgen.densityfunction.op.upscale.UpscaleFunction$Sampler", remap = false)
public abstract class MixinGrid implements RidgeProgram.Grid {
}
