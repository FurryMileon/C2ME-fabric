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

package com.ishland.c2me.opts.worldgen.general.mixin.climate;

import com.ishland.c2me.opts.worldgen.general.common.climate.ChunkClimate;
import com.ishland.c2me.opts.worldgen.general.common.climate.ClimateTreeAccess;
import com.ishland.c2me.opts.worldgen.general.common.climate.PackedClimateTree;
import net.minecraft.world.biome.source.util.MultiNoiseUtil;
import net.minecraft.world.biome.source.util.MultiNoiseUtil.NodeDistanceFunction;
import net.minecraft.world.biome.source.util.MultiNoiseUtil.NoiseValuePoint;
import net.minecraft.world.biome.source.util.MultiNoiseUtil.SearchTree.TreeLeafNode;
import net.minecraft.world.biome.source.util.MultiNoiseUtil.SearchTree.TreeNode;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiNoiseUtil.SearchTree.class)
public abstract class MixinMultiNoiseUtilSearchTree<T> implements ChunkClimate<T> {

    @Shadow
    @Final
    private ThreadLocal<TreeLeafNode<T>> previousResultNode;

    @Unique
    private PackedClimateTree<T> c2me$packed;

    @Unique
    private volatile boolean c2me$exposedToCustomMetric;

    @Inject(method = "<init>(Lnet/minecraft/world/biome/source/util/MultiNoiseUtil$SearchTree$TreeNode;)V", at = @At("RETURN"), require = 1)
    private void c2me$pack(TreeNode<T> root, CallbackInfo ci) {
        // This mixin supplies an interface, so it stays installed even when a
        // foreign mixin overwrites get(). Neither entry point may bypass it.
        if (ChunkClimate.PLAIN_TREE) this.c2me$packed = PackedClimateTree.create(root);
    }

    @Inject(method = "get(Lnet/minecraft/world/biome/source/util/MultiNoiseUtil$NoiseValuePoint;Lnet/minecraft/world/biome/source/util/MultiNoiseUtil$NodeDistanceFunction;)Ljava/lang/Object;",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void c2me$search(NoiseValuePoint target, NodeDistanceFunction<T> metric, CallbackInfoReturnable<T> cir) {
        if (!ClimateTreeAccess.isDefaultMetric(metric)) {
            // Callbacks see the original nodes, whose arrays are exposed by C2ME accessors.
            // Retire the packed view before calling out, including for a reentrant lookup.
            if (!this.c2me$exposedToCustomMetric) {
                this.c2me$exposedToCustomMetric = true;
            }
            return;
        }
        if (target == null || this.c2me$packed == null) return;
        var winner = this.c2me$findClimate(target.temperatureNoise(), target.humidityNoise(),
                target.continentalnessNoise(), target.erosionNoise(), target.depth(), target.weirdnessNoise(),
                (int) (target.temperatureNoise() ^ target.weirdnessNoise()));
        if (winner != null) cir.setReturnValue(ClimateTreeAccess.value(winner));
    }

    @Override
    public TreeLeafNode<T> c2me$findClimate(long t, long h, long c, long e, long depth, long w, int column) {
        PackedClimateTree<T> packed = this.c2me$packed;
        if (packed == null || this.c2me$exposedToCustomMetric || !PackedClimateTree.accepts(t, h, c, e, depth, w)) {
            return null;
        }
        TreeLeafNode<T> previous = this.previousResultNode.get();
        TreeLeafNode<T> winner = packed.search((int) t, (int) h, (int) c, (int) e, (int) depth, (int) w, column, previous);
        if (winner != previous) this.previousResultNode.set(winner);
        return winner;
    }
}
