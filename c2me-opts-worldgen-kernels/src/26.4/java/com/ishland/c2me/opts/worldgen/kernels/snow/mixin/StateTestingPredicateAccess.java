// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.snow.mixin;

import net.minecraft.core.Vec3i;
import net.minecraft.world.level.levelgen.blockpredicates.StateTestingPredicate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = StateTestingPredicate.class, remap = false)
public interface StateTestingPredicateAccess {
    @Accessor("offset") Vec3i c2me$snowOffset();
}
