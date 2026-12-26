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
import com.ishland.c2me.threading.lighting.own.OwnLight;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.chunk.light.ChunkSkyLightProvider;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import java.util.ArrayList;
import java.util.BitSet;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.HeightLimitView;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.chunk.ChunkProvider;
import net.minecraft.world.chunk.light.ChunkLightProvider;
import net.minecraft.world.chunk.light.LightStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;


@Mixin(ChunkLightProvider.class)
public abstract class MixinChunkLightProvider implements EngineSplit.Engine {
    @Shadow @Final protected ChunkProvider chunkProvider;
    @Shadow @Final protected LightStorage<?> lightStorage;

    @Shadow @Final private LongOpenHashSet blockPositionsToCheck;
    @Shadow @Final private LongArrayFIFOQueue queuedLightDecreases;
    @Shadow @Final private LongArrayFIFOQueue queuedLightIncreases;

    @Shadow public abstract int doLightUpdates();

    @Unique private byte c2me$wraps; // 0 unknown, 1 no, 2 yes

    // Own light to merge with this batch's increases, and which of it was merged. An increase queued while
    // one of them is adopted carries its number above vanilla's bits. Numbers go on from batch to batch, so
    // entries a batch left behind when it threw never pass for a later one's.
    @Unique private final ArrayList<OwnLight> c2me$adopted = new ArrayList<>();
    @Unique private final BitSet c2me$merged = new BitSet();
    @Unique private int c2me$numbersBefore;
    @Unique private long c2me$seedsOf;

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

    // Light reaches one section past the world, and BlockPos.offset wraps below -2048 and above 2047.
    @Override
    public boolean c2me$wrapsVertically() {
        byte wraps = this.c2me$wraps;
        if (wraps == 0) {
            wraps = this.chunkProvider.getWorld() instanceof HeightLimitView world
                    && world.getBottomSectionCoord() - 1 > -128 && world.getTopSectionCoord() + 1 < 127
                    ? (byte) 1 : 2;
            this.c2me$wraps = wraps;
        }
        return wraps == 2;
    }

    @Override
    public ChunkProvider c2me$chunks() {
        return this.chunkProvider;
    }

    @Override
    public void c2me$adopt(OwnLight own) {
        this.c2me$adopted.add(own);
        this.c2me$seedsOf = (long) (this.c2me$numbersBefore + this.c2me$adopted.size()) << 32;
    }

    @Override
    public void c2me$release() {
        this.c2me$seedsOf = 0;
    }

    @ModifyVariable(method = "queueLightIncrease", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private long c2me$tagSeed(long packed) {
        return packed >>> 32 == 0 ? packed | this.c2me$seedsOf : packed;
    }

    // Merges after the checks and decreases, as vanilla's increases are.
    @WrapMethod(method = "processLightIncreases")
    private int c2me$mergeOwnLight(Operation<Integer> original) {
        if (this.c2me$adopted.isEmpty()) return original.call();
        try {
            final OwnLight.Engine storage = (OwnLight.Engine) this.lightStorage;
            final boolean sky = (Object) this instanceof ChunkSkyLightProvider;
            for (int i = 0; i < this.c2me$adopted.size(); i++) {
                final OwnLight own = this.c2me$adopted.get(i);
                if (sky ? own.mergeSky(storage) : own.mergeBlock(storage)) this.c2me$merged.set(i);
            }
            return original.call();
        } finally {
            this.c2me$numbersBefore = this.c2me$numbersBefore + this.c2me$adopted.size() & 0x3FFFFFFF;
            this.c2me$adopted.clear();
            this.c2me$merged.clear();
        }
    }

    // A seed whose chunk was merged has nothing left to do: report a level no entry carries.
    @ModifyExpressionValue(method = "processLightIncreases", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/chunk/light/LightStorage;get(J)I"))
    private int c2me$skipMergedSeed(int level, @Local(ordinal = 1) long packed) {
        final int number = (int) (packed >>> 32);
        if (number == 0) return level;
        final int chunk = number - this.c2me$numbersBefore - 1;
        return chunk >= 0 && chunk < this.c2me$adopted.size() && this.c2me$merged.get(chunk) ? 16 : level;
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
