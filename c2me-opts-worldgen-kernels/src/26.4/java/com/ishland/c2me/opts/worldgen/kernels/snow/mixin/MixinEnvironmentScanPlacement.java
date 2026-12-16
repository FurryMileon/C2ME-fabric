// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.snow.mixin;

import com.ishland.c2me.opts.worldgen.kernels.snow.SnowScan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate;
import net.minecraft.world.level.levelgen.blockpredicates.HasSturdyFacePredicate;
import net.minecraft.world.level.levelgen.blockpredicates.MatchingBlockTagPredicate;
import net.minecraft.world.level.levelgen.blockpredicates.SolidPredicate;
import net.minecraft.world.level.levelgen.placement.EnvironmentScanPlacement;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

@Mixin(value = EnvironmentScanPlacement.class, remap = false)
public abstract class MixinEnvironmentScanPlacement {
    @Shadow @Final private Direction directionOfSearch;
    @Shadow @Final private int maxSteps;
    @Shadow @Final private BlockPredicate targetCondition;
    @Shadow @Final private BlockPredicate allowedSearchCondition;

    @Inject(method = "modify", at = @At("HEAD"), cancellable = true)
    private void c2me$scanSnow(PlacementContext context, RandomSource random, BlockPos origin,
                              Consumer<BlockPos> output, CallbackInfo ci) {
        // Snow layers and lush cave vegetation use the same search in opposite directions.
        if (!SnowScan.PLAIN_READS || (directionOfSearch != Direction.DOWN && directionOfSearch != Direction.UP)
                || maxSteps < 1 || maxSteps > 32 || allowedSearchCondition.getClass() != MatchingBlockTagPredicate.class
                || ((MatchingBlockTagPredicateAccess) allowedSearchCondition).c2me$snowTag() != BlockTags.AIR
                || !c2me$zeroOffset(allowedSearchCondition)) return;
        boolean sturdy = targetCondition.getClass() == HasSturdyFacePredicate.class;
        if ((!sturdy && targetCondition.getClass() != SolidPredicate.class) || !c2me$zeroOffset(targetCondition)) return;
        if (SnowScan.tryScan(context.level(), origin, output, directionOfSearch.getStepY(), maxSteps,
                sturdy ? targetCondition : null)) ci.cancel();
    }

    @Unique
    private static boolean c2me$zeroOffset(BlockPredicate predicate) {
        Vec3i offset = predicate instanceof SturdyAccess face ? face.c2me$faceOffset()
                : ((StateTestingPredicateAccess) predicate).c2me$snowOffset();
        return offset != null && (offset.getClass() == Vec3i.class || offset.getClass() == BlockPos.class)
                && Vec3i.ZERO.equals(offset);
    }
}
