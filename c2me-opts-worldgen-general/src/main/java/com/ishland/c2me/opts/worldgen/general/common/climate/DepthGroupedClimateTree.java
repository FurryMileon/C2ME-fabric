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

import net.minecraft.world.biome.source.util.MultiNoiseUtil.NoiseValuePoint;
import net.minecraft.world.biome.source.util.MultiNoiseUtil.ParameterRange;
import net.minecraft.world.biome.source.util.MultiNoiseUtil.SearchTree.TreeLeafNode;

import java.util.Arrays;

final class DepthGroupedClimateTree<T> {

    private static final int[] HORIZONTAL_AXES = {0, 1, 2, 3, 5};
    private static final int[] EDGE_COUNTS = {6, 6, 8, 8, 14};
    private static final ParameterRange[] DEPTHS = {
            new ParameterRange(0, 0), new ParameterRange(10000, 10000),
            new ParameterRange(2000, 9000), new ParameterRange(11000, 11000)
    };
    private static final int CAVE_GROUP = 2;
    private static final int DEEP_GROUP = 3;
    private static final int[] GROUP_SIZES = {3795, 3795, 4, 1};
    private static final int MIN_ROWS = 2 * GROUP_SIZES[0] + GROUP_SIZES[CAVE_GROUP] + GROUP_SIZES[DEEP_GROUP];
    private static final int SURFACE_MASK = 0xffff;
    private static final long OFFSET_COST = 1L; // Vanilla 26.4 scores [0, 0) at zero as distance one.
    private static final ThreadLocal<Column[]> COLUMNS = ThreadLocal.withInitial(() -> new Column[64]);

    private final TreeLeafNode<T>[] leaves;
    private final int[][] edges;
    private final int[] surface;
    private final int[] sparseRanks;
    private final ParameterRange[][] sparseParameters;
    // Cache entries can outlive a tree but hold only primitives and this opaque token.
    private final Object token = new Object();

    private DepthGroupedClimateTree(TreeLeafNode<T>[] leaves, int[][] edges, int[] surface,
                                    int[] sparseRanks, ParameterRange[][] sparseParameters) {
        this.leaves = leaves;
        this.edges = edges;
        this.surface = surface;
        this.sparseRanks = sparseRanks;
        this.sparseParameters = sparseParameters;
    }

    static <T> DepthGroupedClimateTree<T> create(TreeLeafNode<T>[] leaves) {
        if (leaves.length < MIN_ROWS || leaves.length > SURFACE_MASK + 1
                || DEPTHS[0].getDistance(0) != OFFSET_COST) {
            return null;
        }
        int[][] edges = new int[HORIZONTAL_AXES.length][];
        int[] usedEdges = new int[HORIZONTAL_AXES.length];
        int cellCount = 1;
        for (int i = 0; i < edges.length; i++) {
            edges[i] = new int[EDGE_COUNTS[i]];
            cellCount *= EDGE_COUNTS[i] - 1;
        }
        int[] counts = new int[DEPTHS.length];
        int[] sparseRanks = new int[GROUP_SIZES[CAVE_GROUP] + GROUP_SIZES[DEEP_GROUP]];
        ParameterRange[][] sparseParameters = new ParameterRange[sparseRanks.length][];
        for (int rank = 0; rank < leaves.length; rank++) {
            TreeLeafNode<T> leaf = leaves[rank];
            if (leaf == null) {
                continue;
            }
            ParameterRange[] parameters = ClimateTreeAccess.parameters(leaf);
            ParameterRange offset = parameters[6];
            int group = group(parameters[4]);
            if (group < 0 || offset.min() != 0 || offset.max() != 0 || ++counts[group] > GROUP_SIZES[group]) {
                return null;
            }
            if (group >= CAVE_GROUP) {
                int i = counts[group] - 1 + (group == CAVE_GROUP ? 0 : GROUP_SIZES[CAVE_GROUP]);
                sparseRanks[i] = rank;
                sparseParameters[i] = parameters;
                continue;
            }
            // Zero-distance horizontal intervals must be nonempty and use vanilla's
            // exclusive upper bound. PackedClimateTree already checked the integer domain.
            for (int axis = 0; axis < HORIZONTAL_AXES.length; axis++) {
                ParameterRange range = parameters[HORIZONTAL_AXES[axis]];
                if (range.min() >= range.max() || range.getDistance(range.max()) != 1L
                        || !addEdge(edges[axis], usedEdges, axis, (int) range.min())
                        || !addEdge(edges[axis], usedEdges, axis, (int) range.max())) {
                    return null;
                }
            }
        }
        if (!Arrays.equals(counts, GROUP_SIZES) || !Arrays.equals(usedEdges, EDGE_COUNTS)) {
            return null;
        }

        int[] surface = new int[cellCount];
        int[] from = new int[HORIZONTAL_AXES.length];
        int[] to = new int[HORIZONTAL_AXES.length];
        for (int rank = 1; rank < leaves.length; rank++) {
            if (leaves[rank] == null) {
                continue;
            }
            ParameterRange[] parameters = ClimateTreeAccess.parameters(leaves[rank]);
            long depth = parameters[4].min();
            if (depth != 0 && depth != 10000) {
                continue;
            }
            for (int axis = 0; axis < HORIZONTAL_AXES.length; axis++) {
                ParameterRange range = parameters[HORIZONTAL_AXES[axis]];
                from[axis] = Arrays.binarySearch(edges[axis], (int) range.min());
                to[axis] = Arrays.binarySearch(edges[axis], (int) range.max());
            }
            int shift = depth == 0 ? 0 : 16;
            fill(edges, from, to, surface, 0, 0, rank << shift, SURFACE_MASK << shift);
        }
        // Both depth groups must cover the entire horizontal box. Clamping to that
        // box then gives the closest possible point in either group, even outside it.
        for (int cell : surface) {
            if ((cell & SURFACE_MASK) == 0 || cell >>> 16 == 0) {
                return null;
            }
        }
        return new DepthGroupedClimateTree<>(leaves, edges, surface, sparseRanks, sparseParameters);
    }

    // Called only for a target already accepted by PackedClimateTree and its vanilla metric.
    TreeLeafNode<T> search(NoiseValuePoint target, TreeLeafNode<T> previous) {
        int t = (int) target.temperatureNoise();
        int h = (int) target.humidityNoise();
        int c = (int) target.continentalnessNoise();
        int e = (int) target.erosionNoise();
        int w = (int) target.weirdnessNoise();
        int depth = (int) target.depth();
        long firstSurfaceCost = square(DEPTHS[0].getDistance(depth));
        long secondSurfaceCost = square(DEPTHS[1].getDistance(depth));
        long caveCost = square(DEPTHS[CAVE_GROUP].getDistance(depth));
        long deepCost = square(DEPTHS[DEEP_GROUP].getDistance(depth));

        long previousCost = Long.MAX_VALUE;
        if (previous != null) {
            ParameterRange[] parameters = ClimateTreeAccess.parameters(previous);
            previousCost = square(parameters[4].getDistance(depth)) + square(parameters[6].getDistance(0))
                    + horizontalCost(parameters, t, h, c, e, w);
            if (previousCost <= OFFSET_COST + Math.min(Math.min(firstSurfaceCost, secondSurfaceCost), Math.min(caveCost, deepCost))) {
                return previous;
            }
        }

        Column column = this.column(t, h, c, e, w);
        int winner = column.surfaceRanks & SURFACE_MASK;
        long bestCost = firstSurfaceCost + column.surfaceCost;
        int rank = column.surfaceRanks >>> 16;
        long cost = secondSurfaceCost + column.surfaceCost;
        if (better(cost, rank, bestCost, winner)) {
            bestCost = cost;
            winner = rank;
        }
        cost = caveCost + column.caveCost;
        if (better(cost, column.caveRank, bestCost, winner)) {
            bestCost = cost;
            winner = column.caveRank;
        }
        cost = deepCost + column.deepCost;
        rank = this.sparseRanks[GROUP_SIZES[CAVE_GROUP]];
        if (better(cost, rank, bestCost, winner)) {
            bestCost = cost;
            winner = rank;
        }
        return previousCost <= bestCost + OFFSET_COST ? previous : this.leaves[winner];
    }

    private Column column(int t, int h, int c, int e, int w) {
        Column[] columns = COLUMNS.get();
        int hash = (((t * 31 + h) * 31 + c) * 31 + e) * 31 + w;
        int slot = (hash ^ hash >>> 16) & (columns.length - 1);
        Column column = columns[slot];
        if (column == null) {
            columns[slot] = column = new Column();
        } else if (column.token == this.token && column.t == t && column.h == h && column.c == c && column.e == e && column.w == w) {
            return column;
        }

        int[][] edges = this.edges;
        int cell = part(0, edges[0], t);
        cell = part(cell, edges[1], h);
        cell = part(cell, edges[2], c);
        cell = part(cell, edges[3], e);
        cell = part(cell, edges[4], w);
        column.surfaceRanks = this.surface[cell];
        column.surfaceCost = outsideCost(edges[0], t) + outsideCost(edges[1], h) + outsideCost(edges[2], c)
                + outsideCost(edges[3], e) + outsideCost(edges[4], w);
        ParameterRange[][] parameters = this.sparseParameters;
        long cost = horizontalCost(parameters[0], t, h, c, e, w);
        int best = 0;
        for (int i = 1; i < GROUP_SIZES[CAVE_GROUP]; i++) {
            long next = horizontalCost(parameters[i], t, h, c, e, w);
            if (next < cost) {
                cost = next;
                best = i;
            }
        }
        column.caveCost = cost;
        column.caveRank = this.sparseRanks[best];
        column.deepCost = horizontalCost(parameters[GROUP_SIZES[CAVE_GROUP]], t, h, c, e, w);
        column.t = t;
        column.h = h;
        column.c = c;
        column.e = e;
        column.w = w;
        column.token = this.token;
        return column;
    }

    private static boolean better(long cost, int rank, long bestCost, int bestRank) {
        // Both the packed and vanilla walks retain the first improving leaf in DFS order.
        return cost < bestCost || cost == bestCost && rank < bestRank;
    }

    private static int group(ParameterRange depth) {
        for (int i = 0; i < DEPTHS.length; i++) {
            if (DEPTHS[i].equals(depth)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean addEdge(int[] edges, int[] used, int axis, int value) {
        int length = used[axis];
        int i = Arrays.binarySearch(edges, 0, length, value);
        if (i >= 0) {
            return true;
        }
        if (length == edges.length) {
            return false;
        }
        i = ~i;
        System.arraycopy(edges, i, edges, i + 1, length - i);
        edges[i] = value;
        used[axis] = length + 1;
        return true;
    }

    private static void fill(int[][] edges, int[] from, int[] to, int[] surface,
                             int axis, int prefix, int rank, int mask) {
        if (axis == edges.length) {
            if ((surface[prefix] & mask) == 0) {
                surface[prefix] |= rank;
            }
            return;
        }
        int start = prefix * (edges[axis].length - 1);
        for (int i = from[axis]; i < to[axis]; i++) {
            fill(edges, from, to, surface, axis + 1, start + i, rank, mask);
        }
    }

    private static int part(int prefix, int[] edges, int coord) {
        int i = Arrays.binarySearch(edges, coord);
        return prefix * (edges.length - 1) + Math.clamp(i < 0 ? -i - 2 : i, 0, edges.length - 2);
    }

    private static long outsideCost(int[] edges, int coord) {
        return square(Math.max(0, Math.max(edges[0] - coord, coord - edges[edges.length - 1] + 1)));
    }

    private static long horizontalCost(ParameterRange[] parameters, int t, int h, int c, int e, int w) {
        return square(parameters[0].getDistance(t)) + square(parameters[1].getDistance(h))
                + square(parameters[2].getDistance(c)) + square(parameters[3].getDistance(e))
                + square(parameters[5].getDistance(w));
    }

    private static long square(long value) {
        return value * value;
    }

    private static final class Column {
        Object token;
        int t, h, c, e, w;
        int surfaceRanks, caveRank;
        long surfaceCost, caveCost, deepCost;
    }
}
