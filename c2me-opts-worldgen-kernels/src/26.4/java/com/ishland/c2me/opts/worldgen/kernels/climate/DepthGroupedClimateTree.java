// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.climate;

import net.minecraft.world.level.biome.Climate;

import java.util.Arrays;

public final class DepthGroupedClimateTree {
    private static final int[] AXES = {0, 1, 2, 3, 5};
    private static final int[] EDGE_COUNTS = {6, 6, 8, 8, 14};
    private static final Climate.Parameter[] DEPTHS = {
            new Climate.Parameter(0, 0), new Climate.Parameter(10000, 10000),
            new Climate.Parameter(2000, 9000), new Climate.Parameter(11000, 11000)
    };
    private static final int CAVE_GROUP = 2;
    private static final int DEEP_GROUP = 3;
    private static final int[] GROUP_SIZES = {3795, 3795, 4, 1};
    private static final int MIN_ROWS = 2 * GROUP_SIZES[0] + GROUP_SIZES[CAVE_GROUP] + GROUP_SIZES[DEEP_GROUP];
    private static final int SURFACE_MASK = 0xffff;
    private static final long OFFSET_COST = 1L; // Vanilla 26.4 scores [0, 0) at zero as distance one.
    private static final ThreadLocal<Column[]> COLUMNS = ThreadLocal.withInitial(() -> new Column[64]);

    private final Object[] leaves;
    private final int[][] edges;
    private final int[] surface;
    private final int[] sparseRanks;
    private final Climate.Parameter[][] sparseParameters;
    // Cache entries can outlive a tree but hold only primitives and this opaque token.
    private final Object token = new Object();

    private DepthGroupedClimateTree(Object[] leaves, int[][] edges, int[] surface,
                                    int[] sparseRanks, Climate.Parameter[][] sparseParameters) {
        this.leaves = leaves;
        this.edges = edges;
        this.surface = surface;
        this.sparseRanks = sparseRanks;
        this.sparseParameters = sparseParameters;
    }

    public static DepthGroupedClimateTree create(Object[] leaves) {
        if (leaves.length < MIN_ROWS || leaves.length > SURFACE_MASK + 1
                || DEPTHS[0].distance(0) != OFFSET_COST) {
            return null;
        }
        int[][] edges = new int[AXES.length][];
        int[] usedEdges = new int[AXES.length];
        int cellCount = 1;
        for (int i = 0; i < edges.length; i++) {
            edges[i] = new int[EDGE_COUNTS[i]];
            cellCount *= EDGE_COUNTS[i] - 1;
        }
        int[] counts = new int[DEPTHS.length];
        int[] sparseRanks = new int[GROUP_SIZES[CAVE_GROUP] + GROUP_SIZES[DEEP_GROUP]];
        Climate.Parameter[][] sparseParameters = new Climate.Parameter[sparseRanks.length][];
        for (int rank = 0; rank < leaves.length; rank++) {
            Object leaf = leaves[rank];
            if (leaf == null) {
                continue;
            }
            Climate.Parameter[] parameters = ClimateTreeAccess.parameters(leaf);
            Climate.Parameter offset = parameters[6];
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
            for (int axis = 0; axis < AXES.length; axis++) {
                Climate.Parameter p = parameters[AXES[axis]];
                if (p.min() >= p.max() || p.distance(p.max()) != 1L
                        || !addEdge(edges[axis], usedEdges, axis, (int) p.min())
                        || !addEdge(edges[axis], usedEdges, axis, (int) p.max())) {
                    return null;
                }
            }
        }
        if (!Arrays.equals(counts, GROUP_SIZES) || !Arrays.equals(usedEdges, EDGE_COUNTS)) {
            return null;
        }

        int[] surface = new int[cellCount];
        int[] from = new int[AXES.length];
        int[] to = new int[AXES.length];
        for (int rank = 1; rank < leaves.length; rank++) {
            if (leaves[rank] == null) {
                continue;
            }
            Climate.Parameter[] parameters = ClimateTreeAccess.parameters(leaves[rank]);
            long depth = parameters[4].min();
            if (depth != 0 && depth != 10000) {
                continue;
            }
            for (int axis = 0; axis < AXES.length; axis++) {
                Climate.Parameter p = parameters[AXES[axis]];
                from[axis] = Arrays.binarySearch(edges[axis], (int) p.min());
                to[axis] = Arrays.binarySearch(edges[axis], (int) p.max());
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
        return new DepthGroupedClimateTree(leaves, edges, surface, sparseRanks, sparseParameters);
    }

    // Called only for a target already accepted by PackedClimateTree and its vanilla metric.
    public Object search(Climate.TargetPoint target, Object previous) {
        int t = (int) target.temperature(), h = (int) target.humidity();
        int c = (int) target.continentalness(), e = (int) target.erosion(), w = (int) target.weirdness();
        int depth = (int) target.depth();
        long a = square(DEPTHS[0].distance(depth)), b = square(DEPTHS[1].distance(depth));
        long cave = square(DEPTHS[CAVE_GROUP].distance(depth)), deep = square(DEPTHS[DEEP_GROUP].distance(depth));

        long previousCost = Long.MAX_VALUE;
        if (previous != null) {
            Climate.Parameter[] p = ClimateTreeAccess.parameters(previous);
            previousCost = square(p[4].distance(depth)) + square(p[6].distance(0)) + horizontalCost(p, t, h, c, e, w);
            if (previousCost <= OFFSET_COST + Math.min(Math.min(a, b), Math.min(cave, deep))) {
                return previous;
            }
        }

        Column col = this.column(t, h, c, e, w);
        int winner = col.surfaceRanks & SURFACE_MASK;
        a += col.surfaceCost;
        b += col.surfaceCost;
        int next = col.surfaceRanks >>> 16;
        if (better(b, next, a, winner)) {
            a = b;
            winner = next;
        }
        cave += col.caveCost;
        if (better(cave, col.caveRank, a, winner)) {
            a = cave;
            winner = col.caveRank;
        }
        deep += col.deepCost;
        next = this.sparseRanks[GROUP_SIZES[CAVE_GROUP]];
        if (better(deep, next, a, winner)) {
            a = deep;
            winner = next;
        }
        return previousCost <= a + OFFSET_COST ? previous : this.leaves[winner];
    }

    private Column column(int t, int h, int c, int e, int w) {
        Column[] columns = COLUMNS.get();
        int hash = (((t * 31 + h) * 31 + c) * 31 + e) * 31 + w;
        int slot = (hash ^ hash >>> 16) & (columns.length - 1);
        Column col = columns[slot];
        if (col == null) {
            columns[slot] = col = new Column();
        } else if (col.token == this.token && col.t == t && col.h == h && col.c == c && col.e == e && col.w == w) {
            return col;
        }

        int[][] edges = this.edges;
        int cell = part(0, edges[0], t);
        cell = part(cell, edges[1], h);
        cell = part(cell, edges[2], c);
        cell = part(cell, edges[3], e);
        cell = part(cell, edges[4], w);
        col.surfaceRanks = this.surface[cell];
        col.surfaceCost = outsideCost(edges[0], t) + outsideCost(edges[1], h) + outsideCost(edges[2], c)
                + outsideCost(edges[3], e) + outsideCost(edges[4], w);
        Climate.Parameter[][] p = this.sparseParameters;
        long cost = horizontalCost(p[0], t, h, c, e, w);
        int best = 0;
        for (int i = 1; i < GROUP_SIZES[CAVE_GROUP]; i++) {
            long next = horizontalCost(p[i], t, h, c, e, w);
            if (next < cost) {
                cost = next;
                best = i;
            }
        }
        col.caveCost = cost;
        col.caveRank = this.sparseRanks[best];
        col.deepCost = horizontalCost(p[GROUP_SIZES[CAVE_GROUP]], t, h, c, e, w);
        col.t = t;
        col.h = h;
        col.c = c;
        col.e = e;
        col.w = w;
        col.token = this.token;
        return col;
    }

    private static boolean better(long cost, int rank, long bestCost, int bestRank) {
        // Both the packed and vanilla walks retain the first improving leaf in DFS order.
        return cost < bestCost || cost == bestCost && rank < bestRank;
    }

    private static int group(Climate.Parameter depth) {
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

    private static long horizontalCost(Climate.Parameter[] p, int t, int h, int c, int e, int w) {
        return square(p[0].distance(t)) + square(p[1].distance(h)) + square(p[2].distance(c))
                + square(p[3].distance(e)) + square(p[5].distance(w));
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
