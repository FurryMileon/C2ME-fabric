// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.palette.mixin;

import net.minecraft.world.level.chunk.HashMapPalette;
import net.minecraft.world.level.chunk.LinearPalette;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.SingleValuePalette;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Keep each common palette on a separate type profile; leave the volatile data snapshot intact. */
@Mixin(value = PalettedContainer.class, remap = false)
public abstract class MixinPalettedContainer {
    @Redirect(method = {"get(I)Ljava/lang/Object;", "getAndSet(ILjava/lang/Object;)Ljava/lang/Object;"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/Palette;valueFor(I)Ljava/lang/Object;"),
            require = 2)
    private Object c2me$readPalette(Palette<?> palette, int index) {
        if (palette instanceof LinearPalette<?> linear) return linear.valueFor(index);
        if (palette instanceof SingleValuePalette<?> single) return single.valueFor(index);
        if (palette instanceof HashMapPalette<?> hashed) return hashed.valueFor(index);
        return palette.valueFor(index);
    }
}
