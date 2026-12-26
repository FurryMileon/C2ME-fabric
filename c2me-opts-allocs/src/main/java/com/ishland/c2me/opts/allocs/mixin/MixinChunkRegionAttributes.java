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

package com.ishland.c2me.opts.allocs.mixin;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.WorldAccess;
import net.minecraft.world.attribute.EnvironmentAttributeAccess;
import net.minecraft.world.attribute.WorldEnvironmentAttributeAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Every generation step creates a region, and each builds an attribute table from all biomes of the registry.
 * Most steps never ask for it, so build it on first use. Nothing it reads changes while the region lives.
 */
@Mixin(ChunkRegion.class)
public abstract class MixinChunkRegionAttributes {
    @Unique
    private static final boolean c2me$lazyAttributes =
            WorldgenMixins.unmodified(ChunkRegion.class, "<init>", "getEnvironmentAttributes")
            & WorldgenMixins.unmodified(WorldEnvironmentAttributeAccess.class, "builder", "addModifiersFromWorld")
            & WorldgenMixins.unmodified(WorldEnvironmentAttributeAccess.Builder.class);
    @Unique
    private volatile EnvironmentAttributeAccess c2me$attributes;

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/attribute/WorldEnvironmentAttributeAccess$Builder;addModifiersFromWorld(Lnet/minecraft/world/WorldAccess;)Lnet/minecraft/world/attribute/WorldEnvironmentAttributeAccess$Builder;"))
    private WorldEnvironmentAttributeAccess.Builder c2me$skipBiomes(WorldEnvironmentAttributeAccess.Builder builder,
            WorldAccess world, Operation<WorldEnvironmentAttributeAccess.Builder> original) {
        return c2me$lazyAttributes ? builder : original.call(builder, world);
    }

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/attribute/WorldEnvironmentAttributeAccess$Builder;build()Lnet/minecraft/world/attribute/WorldEnvironmentAttributeAccess;"))
    private WorldEnvironmentAttributeAccess c2me$skipBuild(WorldEnvironmentAttributeAccess.Builder builder,
            Operation<WorldEnvironmentAttributeAccess> original) {
        return c2me$lazyAttributes ? null : original.call(builder);
    }

    @WrapMethod(method = "getEnvironmentAttributes")
    private EnvironmentAttributeAccess c2me$buildOnUse(Operation<EnvironmentAttributeAccess> original) {
        if (!c2me$lazyAttributes) return original.call();
        EnvironmentAttributeAccess attributes = this.c2me$attributes;
        if (attributes == null) {
            this.c2me$attributes = attributes = WorldEnvironmentAttributeAccess.builder()
                    .addModifiersFromWorld((ChunkRegion) (Object) this)
                    .build();
        }
        return attributes;
    }
}
