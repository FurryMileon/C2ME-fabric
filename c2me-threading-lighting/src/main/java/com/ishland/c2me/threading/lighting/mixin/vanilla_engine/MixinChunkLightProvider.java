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

package com.ishland.c2me.threading.lighting.mixin.vanilla_engine;

import com.ishland.c2me.threading.lighting.LightPaths;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.ishland.c2me.threading.lighting.EngineSplit;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.chunk.light.ChunkLightProvider;
import net.minecraft.world.chunk.light.LightStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ChunkLightProvider.class)
public abstract class MixinChunkLightProvider implements EngineSplit.Engine {
    @Shadow @Final protected LightStorage<?> lightStorage;

    @Shadow @Final private LongOpenHashSet blockPositionsToCheck;
    @Shadow @Final private LongArrayFIFOQueue queuedLightDecreases;
    @Shadow @Final private LongArrayFIFOQueue queuedLightIncreases;

    @Shadow public abstract int doLightUpdates();

    // Set and read by the thread inside c2me$compute only.
    @Unique private boolean c2me$computing;

    @Shadow
    protected static boolean isTrivialForLighting(BlockState state) {
        throw new AssertionError();
    }

    @Shadow
    public static net.minecraft.util.shape.VoxelShape getOpaqueShape(BlockState state, Direction direction) {
        throw new AssertionError();
    }

    // Most steps are between blocks without occlusion shapes.
    @WrapMethod(method = "shapesCoverFullCube")
    private boolean c2me$shapesCoverFullCube(BlockState source, BlockState target, Direction direction,
                                             Operation<Boolean> original) {
        if (!LightPaths.SHAPES) return original.call(source, target, direction);
        if (isTrivialForLighting(source) && isTrivialForLighting(target)) return false;
        return VoxelShapes.unionCoversFullCube(getOpaqueShape(source, direction),
                getOpaqueShape(target, direction.getOpposite()));
    }

    @WrapWithCondition(method = "doLightUpdates", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/chunk/light/LightStorage;updateLight(Lnet/minecraft/world/chunk/light/ChunkLightProvider;)V"))
    private boolean c2me$mayInstallQueued(LightStorage<?> storage, ChunkLightProvider<?, ?> provider) {
        return !this.c2me$computing;
    }

    @WrapWithCondition(method = "doLightUpdates", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/chunk/light/LightStorage;notifyChanges()V"))
    private boolean c2me$mayPublish(LightStorage<?> storage) {
        return !this.c2me$computing;
    }

    @Override
    public int c2me$pendingEntries() {
        return this.blockPositionsToCheck.size()
                + (this.queuedLightDecreases.size() + this.queuedLightIncreases.size()) / 2;
    }

    @Override
    public int c2me$compute() {
        this.c2me$computing = true;
        try {
            return this.doLightUpdates();
        } finally {
            this.c2me$computing = false;
        }
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void c2me$publish() {
        ((LightStorage) this.lightStorage).updateLight((ChunkLightProvider) (Object) this);
        this.lightStorage.notifyChanges();
    }
}
