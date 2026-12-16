// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.support.mixin;

import com.ishland.c2me.opts.worldgen.kernels.support.StructureSupport;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(value = Beardifier.class, remap = false)
public abstract class MixinBeardifier {
    @Shadow @Final private List<Beardifier.Rigid> pieces;
    @Shadow @Final private List<JigsawJunction> junctions;
    @Shadow @Final private BoundingBox affectedBox;

    // At this point the game has cleared the destination and checked intersection.
    @Inject(method = "sampleVolume", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/levelgen/structure/BoundingBox;minX()I", ordinal = 0), cancellable = true)
    private void c2me$accumulateSupports(SamplerContext context, DensityBuffer output, DensityVolume volume, CallbackInfo ci) {
        if (((Object) this).getClass() == Beardifier.class
                && StructureSupport.fill(output, volume, affectedBox, pieces, junctions)) ci.cancel();
    }
}
