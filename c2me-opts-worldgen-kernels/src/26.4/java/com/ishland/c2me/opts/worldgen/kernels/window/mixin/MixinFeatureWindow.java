// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.window.mixin;

import com.ishland.c2me.opts.worldgen.kernels.window.SectionWindow;
import com.ishland.c2me.opts.worldgen.kernels.window.WindowOwner;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.status.ChunkStep;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = WorldGenRegion.class, remap = false)
public abstract class MixinFeatureWindow implements WindowOwner {
    @Shadow @Final private int centerChunkX;
    @Shadow @Final private int centerChunkZ;
    @Shadow @Final private int writeRadius;
    @Shadow @Final private ChunkStep generatingStep;
    @Unique private SectionWindow c2me$sections;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void c2me$prepareWindow(CallbackInfo ci) {
        if (generatingStep.targetStatus() == ChunkStatus.FEATURES) {
            c2me$sections = SectionWindow.create((WorldGenRegion) (Object) this, writeRadius, centerChunkX, centerChunkZ);
        }
    }

    @Override public SectionWindow c2me$sectionWindow() { return c2me$sections; }
}
