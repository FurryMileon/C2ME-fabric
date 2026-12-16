/*
 * SPDX-License-Identifier: LGPL-3.0-only
 *
 * This file is a part of Concurrent Chunk Management Engine,
 * a mod designed to improve the chunk performance of Minecraft.
 *
 * Copyright (c) 2021-2026 ishland
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation, version 3 only.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.ishland.c2me.opts.worldgen.general.mixin.placement;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.gen.feature.FeaturePlacementContext;
import net.minecraft.world.gen.feature.FeaturePlacer;
import net.minecraft.world.gen.placementmodifier.PlacementModifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

import java.util.ArrayList;
import java.util.List;

@Mixin(value = FeaturePlacer.class, priority = 1000)
public abstract class MixinFeatureChain {
    @Shadow @Final private List<BlockPos> tempPositions;
    @Unique private static final Class<?> c2me$list12 = List.of(1).getClass();
    @Unique private static final Class<?> c2me$listN = List.of().getClass();
    @Unique private static final boolean c2me$plainChain = c2me$canForward();

    @Unique private static boolean c2me$canForward() {
        try {
            for (var method : FeaturePlacer.class.getDeclaredMethods()) {
                var origin = method.getDeclaredAnnotation(MixinMerged.class);
                if (origin != null && !origin.mixin().equals("com.ishland.c2me.opts.worldgen.general.mixin.placement.MixinFeatureChain")) return false;
            }
            return true;
        } catch (LinkageError | TypeNotPresentException unavailable) {
            return false;
        }
    }

    @ModifyVariable(method = "place(Lnet/minecraft/world/gen/feature/PlacedFeature;Lnet/minecraft/util/math/random/Random;Lnet/minecraft/util/math/BlockPos;Z)Z",
            at = @At("STORE"), index = 13, require = 0, allow = 1)
    private int c2me$continueChain(int next, @Local(index = 6) FeaturePlacementContext context,
                                   @Local(argsOnly = true) Random random,
                                   @Local(index = 8) List<PlacementModifier> chain) {
        if (!c2me$plainChain || ((Object) this).getClass() != FeaturePlacer.class || tempPositions.getClass() != ArrayList.class
                || (chain.getClass() != c2me$list12 && chain.getClass() != c2me$listN)) return next;
        // A single output would be pushed and immediately popped. The original pending
        // stack and the emptied scratch are exactly what a callback must see here.
        int size = chain.size();
        while (next < size && tempPositions.size() == 1) {
            BlockPos pos = tempPositions.removeLast();
            chain.get(next++).modify(context, random, pos, tempPositions::add);
        }
        return next;
    }
}
