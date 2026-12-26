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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.ore;

import com.ishland.c2me.opts.worldgen.vanilla.common.ore.OreHeights;
import com.ishland.c2me.opts.worldgen.vanilla.common.ore.OreKernel;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.Heightmap;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.feature.OreFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = OreFeature.class, priority = 1000)
public abstract class MixinOreFeature {
    @WrapOperation(method = "generate", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/StructureWorldAccess;containsYRangeInArea(Lnet/minecraft/world/Heightmap$Type;IIIIII)Z"),
            require = 0, expect = 0)
    private boolean c2me$findColumn(StructureWorldAccess world, Heightmap.Type type, int minX, int minZ, int maxX,
                                    int maxZ, int minY, int maxY, Operation<Boolean> original) {
        if (OreHeights.PLAIN && maxY == Integer.MAX_VALUE && world.getClass() == ChunkRegion.class) {
            var region = (ChunkRegion) world;
            // Reading outside the write zone logs; leave that to vanilla.
            if (region.isWithinSafeArea(new BlockPos(minX, 0, minZ)) && region.isWithinSafeArea(new BlockPos(maxX, 0, maxZ))) {
                return OreHeights.anyAtOrAbove(region, type, minX, minZ, maxX, maxZ, minY);
            }
        }
        return original.call(world, type, minX, minZ, maxX, maxZ, minY, maxY);
    }

    @Inject(method = "generateVeinPart", at = @At("HEAD"), cancellable = true, require = 0, expect = 0)
    private void c2me$placeVein(StructureWorldAccess world, Random random, double startX, double endX,
                                double startZ, double endZ, double startY, double endY, int x, int z, int width,
                                CallbackInfoReturnable<Boolean> cir) {
        OreFeature feature = (OreFeature) (Object) this;
        if (OreKernel.supports(feature, world, width)) {
            cir.setReturnValue(OreKernel.place(feature, world, random, startX, endX, startZ, endZ, startY, endY, x, z, width));
        }
    }
}
