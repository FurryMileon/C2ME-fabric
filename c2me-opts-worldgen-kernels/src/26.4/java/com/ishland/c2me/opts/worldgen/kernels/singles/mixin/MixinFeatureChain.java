// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.singles.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.FeaturePlacer;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

import java.util.ArrayList;
import java.util.List;

@Mixin(value = FeaturePlacer.class, remap = false)
public abstract class MixinFeatureChain {
    @Shadow @Final private List<BlockPos> modifiedPositions;
    @Unique private static final Class<?> c2me$list12 = List.of(1).getClass();
    @Unique private static final Class<?> c2me$listN = List.of().getClass();
    @Unique private static final boolean c2me$plainChain = c2me$canForward();

    @Unique private static boolean c2me$canForward() {
        try {
            for (var method : FeaturePlacer.class.getDeclaredMethods()) {
                var origin = method.getDeclaredAnnotation(MixinMerged.class);
                if (origin != null && !origin.mixin().equals("com.ishland.c2me.opts.worldgen.kernels.singles.mixin.MixinFeatureChain")) return false;
            }
            return true;
        } catch (LinkageError | TypeNotPresentException unavailable) {
            return false;
        }
    }

    @ModifyVariable(method = "place(Lnet/minecraft/world/level/levelgen/placement/PlacedFeature;Lnet/minecraft/util/RandomSource;Lnet/minecraft/core/BlockPos;Z)Z",
            at = @At("STORE"), name = "nextModifierIndex", require = 0, allow = 1)
    private int c2me$continueChain(int next, @Local(name = "context") PlacementContext context,
                                   @Local(argsOnly = true) RandomSource random,
                                   @Local(name = "placement") List<PlacementModifier> chain) {
        if (!c2me$plainChain || ((Object) this).getClass() != FeaturePlacer.class || modifiedPositions.getClass() != ArrayList.class
                || (chain.getClass() != c2me$list12 && chain.getClass() != c2me$listN)) return next;
        // A single output would be pushed and immediately popped. The original pending
        // stack and the emptied scratch are exactly what a callback must see here.
        int size = chain.size();
        while (next < size && modifiedPositions.size() == 1) {
            BlockPos pos = modifiedPositions.removeLast();
            chain.get(next++).modify(context, random, pos, modifiedPositions::add);
        }
        return next;
    }
}
