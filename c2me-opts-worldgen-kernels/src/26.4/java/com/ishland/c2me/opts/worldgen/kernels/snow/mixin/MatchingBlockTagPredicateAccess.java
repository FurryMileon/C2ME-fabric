// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.snow.mixin;

import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.blockpredicates.MatchingBlockTagPredicate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = MatchingBlockTagPredicate.class, remap = false)
public interface MatchingBlockTagPredicateAccess {
    @Accessor("tag") TagKey<Block> c2me$snowTag();
}
