// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.veins.mixin;

import com.ishland.c2me.opts.worldgen.kernels.veins.VeinPattern;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "net.minecraft.world.level.levelgen.densityfunction.generator.GradientFunction$ClampedSampler", remap = false)
public abstract class MixinVeinGradient implements VeinPattern.Gradient {}
