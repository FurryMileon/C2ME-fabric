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

    // Only a first match or a fresh append can set the hint. A packet may
    // reorder (or even duplicate) entries, so retire it before any decoding.
    @Inject(method = "read", at = @At("HEAD"))
    private void c2me$retireHint(FriendlyByteBuf input, IdMap<T> ids, CallbackInfo ci) {
        c2me$hint = 0;
    }

    /**
     * @author C2ME contributors
     * @reason Repeat writes of one material should not linearly scan its dictionary.
     */
    @Overwrite
    public int idFor(T value, PaletteResize<T> resize) {
        final int count = size;
        final T[] entries = values;
        int hint = c2me$hint;
        if (hint < count && entries[hint] == value) return hint;
        for (int i = 0; i < count; i++) {
            if (entries[i] == value) return c2me$hint = i;
        }
        if (count == entries.length) return resize.onResize(bits + 1, value);
        entries[count] = value;
        size = count + 1;
        return c2me$hint = count;
    }
}
