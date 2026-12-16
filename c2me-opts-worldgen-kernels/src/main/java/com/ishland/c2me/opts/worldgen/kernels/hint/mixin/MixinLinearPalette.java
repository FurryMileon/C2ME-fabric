// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.hint.mixin;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.core.IdMap;
import net.minecraft.world.level.chunk.LinearPalette;
import net.minecraft.world.level.chunk.PaletteResize;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LinearPalette.class, remap = false)
public abstract class MixinLinearPalette<T> {
    @Shadow @Final private T[] values;
    @Shadow @Final private int bits;
    @Shadow private int size;
    @Unique private int c2me$hint;

    // Decoding may reorder or duplicate entries. A lookup can reenter idFor
    // before read finishes: do not learn from a partially decoded palette.
    @Inject(method = "read", at = @At("HEAD"))
    private void c2me$retireHint(FriendlyByteBuf input, IdMap<T> ids, CallbackInfo ci) {
        c2me$hint = -1;
    }

    /**
     * @author C2ME contributors
     * @reason Repeat writes of one material should not linearly scan its dictionary.
     */
    @Overwrite
    public int idFor(T value, PaletteResize<T> resize) {
        int hint = c2me$hint;
        if (Integer.compareUnsigned(hint, size) < 0 && values[hint] == value) return hint;
        return c2me$resolve(value, resize);
    }

    @Unique
    private int c2me$resolve(T value, PaletteResize<T> resize) {
        int id = 0;
        while (id < size && values[id] != value) ++id;
        if (id == size) {
            if (id == values.length) return resize.onResize(bits + 1, value);
            values[id] = value;
            size = id + 1;
        }
        if (c2me$hint != -1) c2me$hint = id;
        return id;
    }
}
