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

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.common.placement.SectionBiomeAgreement;
import com.ishland.c2me.opts.worldgen.general.common.placement.SimplePlacement;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.SharedConstants;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.gen.feature.Feature;
import net.minecraft.world.gen.feature.FeaturePlacementContext;
import net.minecraft.world.gen.feature.FeaturePlacer;
import net.minecraft.world.gen.feature.PlacedFeature;
import net.minecraft.world.gen.placementmodifier.AbstractConditionalPlacementModifier;
import net.minecraft.world.gen.placementmodifier.BiomePlacementModifier;
import net.minecraft.world.gen.placementmodifier.PlacementModifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.function.Consumer;

/** Hands a lone output straight to the next modifier without changing vanilla's placement order. */
@Mixin(value = FeaturePlacer.class, priority = 1000)
public abstract class MixinFeaturePlacer {
    @Unique private static final boolean c2me$plainPlacer = WorldgenMixins.unmodified(FeaturePlacer.class, "place");
    @Unique private static final boolean c2me$plainBiomeFilter = WorldgenMixins.unmodified(
            BiomePlacementModifier.class, AbstractConditionalPlacementModifier.class, PlacementModifier.class)
            & WorldgenMixins.unmodified(BlockPos.class, "getX", "getY", "getZ");

    @Shadow
    @Final
    private List<BlockPos> tempPositions;

    @Unique private Consumer<BlockPos> c2me$output;
    @Unique private SectionBiomeAgreement c2me$biomeAgreement;

    // Before the first push, after vanilla has obtained the feature and its modifiers.
    @Inject(method = "place(Lnet/minecraft/world/gen/feature/PlacedFeature;Lnet/minecraft/util/math/random/Random;Lnet/minecraft/util/math/BlockPos;Z)Z",
            at = @At(value = "FIELD", target = "Lnet/minecraft/world/gen/feature/FeaturePlacer;posStack:Ljava/util/List;", ordinal = 0),
            require = 0, expect = 0, allow = 1, cancellable = true)
    private void c2me$placeDirectly(PlacedFeature placed, Random random, BlockPos origin, boolean withFeature,
                                    CallbackInfoReturnable<Boolean> cir, @Local(index = 6) FeaturePlacementContext context,
                                    @Local(index = 7) Feature feature, @Local(index = 8) List<PlacementModifier> chain) {
        if (!c2me$plainPlacer || !c2me$plainBiomeFilter || SharedConstants.DEBUG_FEATURE_COUNT
                || !((Object) this instanceof SimplePlacement.Owner owner)) return;
        SimplePlacement decoration = owner.c2me$getDecoration();
        if (decoration == null) return;
        if (origin.getClass() != BlockPos.class || !SimplePlacement.supports(chain)) {
            // A foreign modifier can retain the vanilla output consumer and feed it during a later call.
            owner.c2me$setDecoration(null);
            return;
        }
        cir.setReturnValue(decoration.place(chain, 0, context, feature, random, origin));
    }

    @ModifyVariable(method = "place(Lnet/minecraft/world/gen/feature/PlacedFeature;Lnet/minecraft/util/math/random/Random;Lnet/minecraft/util/math/BlockPos;Z)Z",
            at = @At("STORE"), index = 13, require = 0, expect = 0, allow = 1)
    private int c2me$followSingleOutput(int next, @Local(argsOnly = true) Random random,
                                        @Local(index = 6) FeaturePlacementContext context,
                                        @Local(index = 8) List<PlacementModifier> chain) {
        if (c2me$plainPlacer) {
            while (tempPositions.size() == 1 && next < chain.size()) {
                PlacementModifier modifier = chain.get(next++);
                BlockPos pos = tempPositions.removeLast();
                if (c2me$plainBiomeFilter && modifier.getClass() == BiomePlacementModifier.class
                        && ((Object) this).getClass() == FeaturePlacer.class) {
                    if (c2me$biomeAgreement == null) c2me$biomeAgreement = new SectionBiomeAgreement();
                    int verdict = c2me$biomeAgreement.test(context, pos.getX(), pos.getY(), pos.getZ());
                    if (verdict != SectionBiomeAgreement.MIXED) {
                        if (verdict == SectionBiomeAgreement.ALL) tempPositions.add(pos);
                        continue;
                    }
                }
                if (c2me$output == null) c2me$output = tempPositions::add;
                modifier.modify(context, random, pos, c2me$output);
            }
        }
        return next;
    }
}
