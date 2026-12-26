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

import com.ishland.c2me.threading.lighting.DeferringLighting;
import com.ishland.c2me.threading.lighting.EngineSplit;
import com.ishland.c2me.threading.lighting.own.OwnLight;
import com.ishland.c2me.threading.lighting.own.OwnLightSource;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.world.chunk.ChunkNibbleArray;
import net.minecraft.world.chunk.light.ChunkLightProvider;
import net.minecraft.world.chunk.light.LightingProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hands the block engine's calls to another thread while a batch of the server's light tasks runs, see
 * {@link EngineSplit}. Each method calls the block engine first, so that call is the first invocation.
 */
@Mixin(LightingProvider.class)
public class MixinDeferBlockLight implements DeferringLighting {
    @Unique private EngineSplit c2me$deferTo;

    @Unique private OwnLight c2me$passing;

    @Inject(method = "propagateLight", at = @At("HEAD"))
    private void c2me$takeOwnLight(ChunkPos pos, CallbackInfo ci) {
        this.c2me$passing = (Object) this instanceof OwnLightSource source ? source.c2me$takeOwnLight(pos) : null;
    }

    @Inject(method = "propagateLight", at = @At("RETURN"))
    private void c2me$dropOwnLight(ChunkPos pos, CallbackInfo ci) {
        this.c2me$passing = null;
    }

    @Override
    public void c2me$deferBlockLight(EngineSplit split) {
        this.c2me$deferTo = split;
    }

    @WrapWithCondition(method = "checkBlock", at = @At(value = "INVOKE", ordinal = 0, target =
            "Lnet/minecraft/world/chunk/light/ChunkLightProvider;checkBlock(Lnet/minecraft/util/math/BlockPos;)V"))
    private boolean c2me$deferCheck(ChunkLightProvider<?, ?> block, BlockPos pos) {
        final EngineSplit split = this.c2me$deferTo;
        if (split == null) return true;
        final BlockPos fixed = pos.toImmutable();
        split.handOver(() -> block.checkBlock(fixed));
        return false;
    }

    @WrapWithCondition(method = "setSectionStatus", at = @At(value = "INVOKE", ordinal = 0, target =
            "Lnet/minecraft/world/chunk/light/ChunkLightProvider;setSectionStatus(Lnet/minecraft/util/math/ChunkSectionPos;Z)V"))
    private boolean c2me$deferSectionStatus(ChunkLightProvider<?, ?> block, ChunkSectionPos pos, boolean empty) {
        final EngineSplit split = this.c2me$deferTo;
        if (split == null) return true;
        split.handOver(() -> block.setSectionStatus(pos, empty));
        return false;
    }

    @WrapWithCondition(method = "setColumnEnabled", at = @At(value = "INVOKE", ordinal = 0, target =
            "Lnet/minecraft/world/chunk/light/ChunkLightProvider;setColumnEnabled(Lnet/minecraft/util/math/ChunkPos;Z)V"))
    private boolean c2me$deferColumn(ChunkLightProvider<?, ?> block, ChunkPos pos, boolean enabled) {
        final EngineSplit split = this.c2me$deferTo;
        if (split == null) return true;
        split.handOver(() -> block.setColumnEnabled(pos, enabled));
        return false;
    }

    @WrapWithCondition(method = "propagateLight", at = @At(value = "INVOKE", ordinal = 0, target =
            "Lnet/minecraft/world/chunk/light/ChunkLightProvider;propagateLight(Lnet/minecraft/util/math/ChunkPos;)V"))
    private boolean c2me$lightSources(ChunkLightProvider<?, ?> block, ChunkPos pos) {
        final EngineSplit split = this.c2me$deferTo;
        final OwnLight own = this.c2me$passing;
        if (split != null) {
            split.handOver(() -> c2me$propagate(block, pos, own));
            return false;
        }
        c2me$propagate(block, pos, own);
        return false;
    }

    @WrapOperation(method = "propagateLight", at = @At(value = "INVOKE", ordinal = 1, target =
            "Lnet/minecraft/world/chunk/light/ChunkLightProvider;propagateLight(Lnet/minecraft/util/math/ChunkPos;)V"))
    private void c2me$skySources(ChunkLightProvider<?, ?> sky, ChunkPos pos, Operation<Void> original) {
        final OwnLight own = this.c2me$passing;
        if (own == null) {
            original.call(sky, pos);
            return;
        }
        this.c2me$passing = null;
        ((EngineSplit.Engine) sky).c2me$adopt(own);
        try {
            original.call(sky, pos);
        } finally {
            ((EngineSplit.Engine) sky).c2me$release();
        }
    }

    @Unique
    private static void c2me$propagate(ChunkLightProvider<?, ?> block, ChunkPos pos, OwnLight own) {
        if (own != null) ((EngineSplit.Engine) block).c2me$adopt(own);
        try {
            block.propagateLight(pos);
        } finally {
            ((EngineSplit.Engine) block).c2me$release();
        }
    }

    @WrapWithCondition(method = "setRetainData", at = @At(value = "INVOKE", ordinal = 0, target =
            "Lnet/minecraft/world/chunk/light/ChunkLightProvider;setRetainColumn(Lnet/minecraft/util/math/ChunkPos;Z)V"))
    private boolean c2me$deferRetain(ChunkLightProvider<?, ?> block, ChunkPos pos, boolean retain) {
        final EngineSplit split = this.c2me$deferTo;
        if (split == null) return true;
        split.handOver(() -> block.setRetainColumn(pos, retain));
        return false;
    }

    @WrapWithCondition(method = "enqueueSectionData", at = @At(value = "INVOKE", ordinal = 0, target =
            "Lnet/minecraft/world/chunk/light/ChunkLightProvider;enqueueSectionData(JLnet/minecraft/world/chunk/ChunkNibbleArray;)V"))
    private boolean c2me$deferData(ChunkLightProvider<?, ?> block, long section, ChunkNibbleArray data) {
        final EngineSplit split = this.c2me$deferTo;
        if (split == null) return true;
        split.handOver(() -> block.enqueueSectionData(section, data));
        return false;
    }
}
