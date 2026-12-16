// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.sculk.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.SculkSpreader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = SculkSpreader.ChargeCursor.class, remap = false)
public interface ChargeCursorAccess {
    @Invoker("isPosUnreasonable") boolean c2me$unreasonable(BlockPos origin);
    @Accessor("charge") int c2me$charge();
}
