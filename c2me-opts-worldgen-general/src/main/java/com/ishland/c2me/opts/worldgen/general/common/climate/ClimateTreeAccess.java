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

package com.ishland.c2me.opts.worldgen.general.common.climate;

import com.ishland.c2me.base.mixin.access.IMultiNoiseUtilSearchTreeTreeBranchNode;
import com.ishland.c2me.base.mixin.access.IMultiNoiseUtilSearchTreeTreeLeafNode;
import com.ishland.c2me.base.mixin.access.IMultiNoiseUtilSearchTreeTreeNode;
import net.minecraft.world.biome.source.util.MultiNoiseUtil.NodeDistanceFunction;
import net.minecraft.world.biome.source.util.MultiNoiseUtil.ParameterRange;
import net.minecraft.world.biome.source.util.MultiNoiseUtil.SearchTree.TreeBranchNode;
import net.minecraft.world.biome.source.util.MultiNoiseUtil.SearchTree.TreeLeafNode;
import net.minecraft.world.biome.source.util.MultiNoiseUtil.SearchTree.TreeNode;

public final class ClimateTreeAccess {

    // Identify the default by identity, but keep vanilla scoring when the packed path is unavailable.
    private static final NodeDistanceFunction<?> DEFAULT_METRIC = TreeNode::getSquaredDistance;

    private ClimateTreeAccess() {
    }

    @SuppressWarnings("unchecked") // The distance depends only on the node's parameter ranges, not on T.
    public static <T> NodeDistanceFunction<T> defaultMetric() {
        return (NodeDistanceFunction<T>) DEFAULT_METRIC;
    }

    public static boolean isDefaultMetric(NodeDistanceFunction<?> metric) {
        return metric == DEFAULT_METRIC;
    }

    static ParameterRange[] parameters(TreeNode<?> node) {
        return ((IMultiNoiseUtilSearchTreeTreeNode) node).getParameters();
    }

    @SuppressWarnings("unchecked")
    static <T> TreeNode<T>[] children(TreeBranchNode<T> branch) {
        return ((IMultiNoiseUtilSearchTreeTreeBranchNode<T>) (Object) branch).getSubTree();
    }

    @SuppressWarnings("unchecked")
    public static <T> T value(TreeLeafNode<T> leaf) {
        return ((IMultiNoiseUtilSearchTreeTreeLeafNode<T>) (Object) leaf).getValue();
    }
}
