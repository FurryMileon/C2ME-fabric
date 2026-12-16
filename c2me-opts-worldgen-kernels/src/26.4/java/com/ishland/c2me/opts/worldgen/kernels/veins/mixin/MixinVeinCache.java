// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.veins.mixin;

import com.ishland.c2me.opts.worldgen.kernels.veins.VeinField;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.level.levelgen.densityfunction.DensityBufferArena;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SamplerContext.class, remap = false)
public abstract class MixinVeinCache implements VeinField.Owner {
    @Unique private boolean c2me$cached;
    @Unique private VeinField c2me$pending;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void c2me$noteOwnership(ContextMap fields, DensityBufferArena arena, boolean cached, CallbackInfo ci) {
        c2me$cached = cached;
    }

    @Override public boolean c2me$canDefer() { return c2me$cached; }
    @Override public VeinField c2me$veins() { return c2me$pending; }
    @Override public void c2me$defer(VeinField field) { c2me$pending = field; }

    @Inject(method = "getCacheCell", at = @At("HEAD"))
    private void c2me$restoreGrid(int id, CallbackInfoReturnable<?> cir) {
        VeinField field = c2me$pending;
        if (field != null && field.uses(id)) {
            // Detach before calling the normal volume path, which reenters getCacheCell.
            c2me$pending = null;
            field.materialize((SamplerContext) (Object) this);
        }
    }

    @Inject(method = "clearCaches", at = @At("HEAD"))
    private void c2me$releaseGrid(CallbackInfo ci) { c2me$pending = null; }
}
