// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.readzone.mixin;

import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.Strategy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = PalettedContainer.class, remap = false)
public interface BlockPaletteAccess {
    @Accessor("strategy") Strategy<?> c2me$blockStrategy();
}
