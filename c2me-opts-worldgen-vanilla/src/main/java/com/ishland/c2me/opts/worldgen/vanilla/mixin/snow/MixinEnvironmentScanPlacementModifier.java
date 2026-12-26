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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.snow;

import com.ishland.c2me.opts.worldgen.vanilla.common.snow.SnowScan;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3i;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.gen.blockpredicate.BlockPredicate;
import net.minecraft.world.gen.blockpredicate.HasSturdyFacePredicate;
import net.minecraft.world.gen.blockpredicate.MatchingBlockTagPredicate;
import net.minecraft.world.gen.blockpredicate.SolidBlockPredicate;
import net.minecraft.world.gen.feature.FeaturePlacementContext;
import net.minecraft.world.gen.placementmodifier.EnvironmentScanPlacementModifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

@Mixin(value = EnvironmentScanPlacementModifier.class, priority = 1000)
public abstract class MixinEnvironmentScanPlacementModifier {
    @Shadow @Final private Direction direction;
    @Shadow @Final private int maxSteps;
    @Shadow @Final private BlockPredicate targetPredicate;
    @Shadow @Final private BlockPredicate allowedSearchPredicate;

    @Inject(method = "modify", at = @At("HEAD"), cancellable = true)
    private void c2me$scanSnow(FeaturePlacementContext context, Random random, BlockPos origin,
                              Consumer<BlockPos> output, CallbackInfo ci) {
        // Snow layers and lush cave vegetation use the same search in opposite directions.
        if (!SnowScan.PLAIN_READS || (direction != Direction.DOWN && direction != Direction.UP)
                || maxSteps < 1 || maxSteps > 32 || allowedSearchPredicate.getClass() != MatchingBlockTagPredicate.class
                || ((MatchingBlockTagPredicateAccess) allowedSearchPredicate).c2me$snowTag() != BlockTags.AIR
                || !c2me$zeroOffset(allowedSearchPredicate)) return;
        boolean sturdy = targetPredicate.getClass() == HasSturdyFacePredicate.class;
        if ((!sturdy && targetPredicate.getClass() != SolidBlockPredicate.class) || !c2me$zeroOffset(targetPredicate)) return;
        if (SnowScan.tryScan(context.world(), origin, output, direction.getOffsetY(), maxSteps,
                sturdy ? targetPredicate : null)) ci.cancel();
    }

    @Unique
    private static boolean c2me$zeroOffset(BlockPredicate predicate) {
        Vec3i offset = predicate instanceof SturdyAccess face ? face.c2me$faceOffset()
                : ((OffsetPredicateAccess) predicate).c2me$snowOffset();
        return offset != null && (offset.getClass() == Vec3i.class || offset.getClass() == BlockPos.class)
                && Vec3i.ZERO.equals(offset);
    }
}
