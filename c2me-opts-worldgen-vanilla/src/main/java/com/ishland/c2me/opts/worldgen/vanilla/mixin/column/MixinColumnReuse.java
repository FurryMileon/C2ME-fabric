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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.column;

import com.ishland.c2me.opts.worldgen.vanilla.common.column.ColumnReuse;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.chunk.AquiferSampler;
import net.minecraft.world.gen.chunk.ChunkNoiseSampler;
import net.minecraft.world.gen.chunk.VerticalBlockSample;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Arrays;

/**
 * The reused column holds air above its highest set index. Keep that true by storing every
 * block up to the new height, air included, and clearing only what the last column left above it.
 */
@Mixin(value = ChunkNoiseSampler.class, priority = 1000)
public abstract class MixinColumnReuse {
    @Shadow @Final private VerticalBlockSample verticalBlockSample;
    @Shadow @Final private SamplingRegion region;
    @Shadow @Final private int[] maxYs;
    @Shadow @Final private AquiferSampler aquiferSampler;
    @Shadow @Final private PooledSampleBuffer densityBuffer;
    // Index of the block the column loop is at.
    @Unique private int c2me$columnY;

    @WrapOperation(method = "getColumnSample", require = 1, at = @At(value = "INVOKE", target =
            "Ljava/util/Arrays;fill([Ljava/lang/Object;Ljava/lang/Object;)V"))
    private void c2me$clearAboveColumn(Object[] states, Object air, Operation<Void> original, int x, int z) {
        if (!ColumnReuse.SUPPORTED) {
            original.call(states, air);
            return;
        }
        this.c2me$columnY = 0;
        int from = this.maxYs[x + z * this.region.sizeX()] + 1;
        int to = this.verticalBlockSample.getMaxSetIndex() + 1;
        if (from < to) Arrays.fill(states, from, to, air);
    }

    @Inject(method = "getColumnSample", cancellable = true, require = 0, expect = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/math/noise/SamplingRegion;getIndex(III)I"))
    private void c2me$fillFromDensity(int x, int z, CallbackInfoReturnable<VerticalBlockSample> ci) {
        if (!ColumnReuse.DIRECT || this.region.stepBlockY() != 1 || this.densityBuffer.getClass() != PooledSampleBuffer.class
                || this.verticalBlockSample.getClass() != VerticalBlockSample.class
                || this.aquiferSampler.getClass() != AquiferSampler.Impl.class
                || !(this.aquiferSampler instanceof ColumnReuse.Aquifer aquifer)) return;
        VerticalBlockSample column = this.verticalBlockSample;
        ColumnStates data = (ColumnStates) column;
        aquifer.c2me$fillColumn(this.region.translateX(x), this.region.translateZ(z), this.region.minBlockY(),
                column.getMaxSetIndex(), this.densityBuffer.getElems(), this.region.getIndex(x, 0, z),
                data.c2me$states(), data.c2me$fluidUpdates());
        ci.setReturnValue(column);
    }

    // Not a wrapped call: that boxes the arguments of every block whenever the loop is not fully inlined.
    @ModifyExpressionValue(method = "getColumnSample", require = 1, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/gen/chunk/AquiferSampler;apply(IIID)Lnet/minecraft/block/BlockState;"))
    private BlockState c2me$storeAir(BlockState state) {
        if (ColumnReuse.SUPPORTED) {
            if (state == VerticalBlockSample.AIR) {
                ((ColumnStates) this.verticalBlockSample).c2me$states()[this.c2me$columnY] = state;
            }
            this.c2me$columnY++;
        }
        return state;
    }
}
