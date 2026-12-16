// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.snow.mixin;

import net.minecraft.core.Vec3i;
import net.minecraft.world.level.levelgen.blockpredicates.HasSturdyFacePredicate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = HasSturdyFacePredicate.class, remap = false)
public interface SturdyAccess {
    @Accessor("offset") Vec3i c2me$faceOffset();
}
