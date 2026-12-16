// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.cave.mixin;

import com.ishland.c2me.opts.worldgen.kernels.cave.CaveBand;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "net.minecraft.world.level.levelgen.densityfunction.op.IntervalSelectFunction$Sampler", remap = false)
public abstract class MixinInterval implements CaveBand.Choice {
}
