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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.terrain;

import com.ishland.c2me.opts.worldgen.vanilla.common.terrain.ColumnFill;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.carver.CarvingMask;
import net.minecraft.world.gen.chunk.AquiferSampler;
import net.minecraft.world.gen.chunk.ChunkNoiseSampler;
import net.minecraft.world.gen.chunk.VerticalBlockSample;
import net.minecraft.world.gen.surfacebuilder.BlockStateRule;
import net.minecraft.world.gen.surfacebuilder.MaterialRuleContext;
import net.minecraft.world.gen.surfacebuilder.SurfaceSampler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = SurfaceSampler.class, priority = 1000)
public abstract class MixinSurfaceSampler {
    @Shadow @Final private MaterialRuleContext materialRuleContext;
    @Shadow @Final private BlockStateRule blockStateRule;
    @Shadow @Final private BlockPos.Mutable tempPos;

    @Unique private ColumnFill c2me$columns;

    @WrapMethod(method = "fillChunk")
    private void c2me$prepareColumnFill(Chunk chunk, ChunkNoiseSampler sampler, CarvingMask carving, Operation<Void> original) {
        ColumnFill columns = ColumnFill.create(chunk, carving);
        this.c2me$columns = columns;
        try {
            original.call(chunk, sampler, carving);
        } finally {
            this.c2me$columns = null;
        }
    }

    @WrapOperation(method = "fillChunk", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/gen/surfacebuilder/SurfaceSampler;populateAquifers(Lnet/minecraft/world/chunk/Chunk;Lnet/minecraft/world/gen/chunk/VerticalBlockSample;IILnet/minecraft/world/gen/carver/CarvingMask$Column;Lnet/minecraft/world/gen/chunk/AquiferSampler;)V"))
    private void c2me$fillColumn(SurfaceSampler instance, Chunk chunk, VerticalBlockSample sample, int x, int z,
                                 CarvingMask.Column carving, AquiferSampler aquifer, Operation<Void> original) {
        ColumnFill columns = this.c2me$columns;
        if (columns == null) {
            original.call(instance, chunk, sample, x, z, carving, aquifer);
            return;
        }
        columns.fill(sample, x, z, aquifer, this.materialRuleContext, this.blockStateRule, this.tempPos);
    }
}
