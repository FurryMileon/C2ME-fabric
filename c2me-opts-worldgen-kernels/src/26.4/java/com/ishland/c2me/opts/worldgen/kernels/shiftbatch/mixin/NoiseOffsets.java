// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.shiftbatch.mixin;

import net.minecraft.world.level.levelgen.synth.GradientNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = GradientNoise.class, remap = false)
public interface NoiseOffsets {
    @Accessor("offsetX") double c2me$offsetX();
    @Accessor("offsetY") double c2me$offsetY();
    @Accessor("offsetZ") double c2me$offsetZ();
}
