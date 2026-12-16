// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.support.mixin;

import net.minecraft.world.level.levelgen.Beardifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = Beardifier.class, remap = false)
public interface BeardContributions {
    @Invoker("getBuryContribution")
    static float bury(float x, float y, float z) { throw new AssertionError(); }

    @Invoker("getBeardContribution")
    static float beard(int x, int y, int z, int height) { throw new AssertionError(); }
}
