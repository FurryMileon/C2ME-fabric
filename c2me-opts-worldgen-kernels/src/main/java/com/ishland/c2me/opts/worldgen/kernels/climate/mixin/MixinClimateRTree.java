// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.climate.mixin;

import com.ishland.c2me.opts.worldgen.kernels.climate.ClimateTreeAccess;
import com.ishland.c2me.opts.worldgen.kernels.climate.PackedClimateTree;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.world.level.biome.Climate$RTree", remap = false)
public abstract class MixinClimateRTree<T> {
    @Shadow @Final private ThreadLocal<Object> lastResult;

    @Unique private PackedClimateTree c2me$packed;
    @Unique private volatile boolean c2me$exposedToCustomMetric;

    @Inject(method = "<init>(Lnet/minecraft/world/level/biome/Climate$RTree$Node;)V", at = @At("RETURN"), require = 1)
    private void c2me$pack(@Coerce Object root, CallbackInfo ci) {
        this.c2me$packed = PackedClimateTree.create(root);
    }

    @Inject(method = "search(Lnet/minecraft/world/level/biome/Climate$TargetPoint;Lnet/minecraft/world/level/biome/Climate$DistanceMetric;)Ljava/lang/Object;",
            at = @At("HEAD"), cancellable = true, require = 1)
    @SuppressWarnings("unchecked")
    private void c2me$search(Climate.TargetPoint target, @Coerce Object metric, CallbackInfoReturnable<T> cir) {
        if (metric != ClimateTreeAccess.DEFAULT_METRIC) {
            // Callbacks see the original nodes (whose arrays are exposed by C2ME accessors).
            // Retire this tree's packed view before calling out, including for a reentrant lookup.
            if (!this.c2me$exposedToCustomMetric) {
                this.c2me$exposedToCustomMetric = true;
            }
            return;
        }
        PackedClimateTree packed = this.c2me$packed;
        if (packed == null || this.c2me$exposedToCustomMetric || !PackedClimateTree.accepts(target)) {
            return;
        }
        Object previous = this.lastResult.get();
        Object winner = packed.search(target, previous);
        if (winner != previous) {
            this.lastResult.set(winner);
        }
        cir.setReturnValue((T) ClimateTreeAccess.value(winner));
    }
}
