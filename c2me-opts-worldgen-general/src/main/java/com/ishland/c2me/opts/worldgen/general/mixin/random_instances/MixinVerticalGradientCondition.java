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

package com.ishland.c2me.opts.worldgen.general.mixin.random_instances;

import com.ishland.c2me.base.mixin.access.IXoroshiro128PlusPlusRandomDeriver;
import com.ishland.c2me.opts.worldgen.general.common.random_instances.RandomUtils;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.math.random.RandomSplitter;
import net.minecraft.util.math.random.Xoroshiro128PlusPlusRandom;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "net.minecraft.world.gen.surfacebuilder.VerticalGradientMaterialCondition$1")
public abstract class MixinVerticalGradientCondition {

    // The predicate belongs to one material context. Its only draw is nextFloat().
    @Unique private Random c2me$random;

    @WrapOperation(method = "test", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/math/random/RandomSplitter;split(III)Lnet/minecraft/util/math/random/Random;"))
    private Random reuseRandom(RandomSplitter splitter, int x, int y, int z, Operation<Random> original) {
        // The constructor substitutes a nonzero state for (0, 0); derive() writes the raw state.
        if (splitter.getClass() != Xoroshiro128PlusPlusRandom.Splitter.class
                || ((IXoroshiro128PlusPlusRandomDeriver) splitter).getSeedHi() == 0L) {
            return original.call(splitter, x, y, z);
        }
        if (this.c2me$random == null) this.c2me$random = RandomUtils.getRandom(splitter);
        RandomUtils.derive(splitter, this.c2me$random, x, y, z);
        return this.c2me$random;
    }
}
