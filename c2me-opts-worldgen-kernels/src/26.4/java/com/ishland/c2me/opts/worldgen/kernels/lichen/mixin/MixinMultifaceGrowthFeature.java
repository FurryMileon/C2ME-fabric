// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.lichen.mixin;

import com.ishland.c2me.opts.worldgen.kernels.lichen.LichenSearch;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderSet;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.MultifaceGrowthFeature;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(value = MultifaceGrowthFeature.class, remap = false)
public abstract class MixinMultifaceGrowthFeature {
    @Shadow @Final private Block placeBlock;
    @Shadow @Final private HolderSet<Block> canBePlacedOn;

    @ModifyExpressionValue(method = "place", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lnet/minecraft/world/level/levelgen/feature/MultifaceGrowthFeature;searchRange:I"), require = 0, allow = 1)
    private int c2me$skipLichenRetries(int limit, @Local(name = "i") int attempt,
                                     @Local(name = "searchDirection") Direction search,
                                     @Local(name = "placementDirections") List<Direction> directions,
                                     @Local(argsOnly = true) WorldGenLevel level, @Local(argsOnly = true) BlockPos origin) {
        // In 26.4 the inner loop always sets pos to origin + searchDirection.
        // Leave the first attempt and the preceding per-direction shuffle alone.
        if (attempt != 1 || limit != 20 || placeBlock != Blocks.GLOW_LICHEN
                || !(canBePlacedOn instanceof HolderSet.Direct<Block> supports)) return limit;
        return LichenSearch.canSkip(level, origin, search, directions, supports) ? attempt : limit;
    }
}
