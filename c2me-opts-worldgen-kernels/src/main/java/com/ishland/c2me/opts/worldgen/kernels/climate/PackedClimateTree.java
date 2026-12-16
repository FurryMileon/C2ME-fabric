// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.climate;

import net.minecraft.world.level.biome.Climate;

import java.util.Arrays;

public final class PackedClimateTree {
    // Differences fit a signed int; seven squared differences fit a signed long.
    private static final long COORD_BIAS = 1L << 29;
    private static final int TEMPERATURE = 0;
    private static final int HUMIDITY = 2;
    private static final int CONTINENTALNESS = 4;
    private static final int EROSION = 6;
    private static final int DEPTH = 8;
    private static final int WEIRDNESS = 10;
    private static final int OFFSET = 12;
    private static final int END = 13;
    private static final int STRIDE = 14;

    // Vanilla preorder. END jumps past an entire subtree, or to the next row for a leaf.
    private final int[] bounds;
    private final Object[] leaves;
    private final long[] depthSpans;
    private final long minOffsetCost;

    private PackedClimateTree(int[] bounds, Object[] leaves, long[] depthSpans, long minOffsetCost) {
        this.bounds = bounds;
        this.leaves = leaves;
        this.depthSpans = depthSpans;
        this.minOffsetCost = minOffsetCost;
    }

    public static PackedClimateTree create(Object root) {
        long size = countNodes(root);
        if (size > Integer.MAX_VALUE / STRIDE) {
            return null;
        }
        Builder builder = new Builder((int) size);
        if (!builder.append(root)) {
            return null;
        }
        return builder.finish();
    }

    private static long countNodes(Object node) {
        long count = 1;
        if (ClimateTreeAccess.isBranch(node)) {
            for (Object child : ClimateTreeAccess.children(node)) {
                count += countNodes(child);
            }
        }
        return count;
    }

    public static boolean accepts(Climate.TargetPoint point) {
        return point != null && fits((point.temperature() + COORD_BIAS) | (point.humidity() + COORD_BIAS)
                | (point.continentalness() + COORD_BIAS) | (point.erosion() + COORD_BIAS)
                | (point.depth() + COORD_BIAS) | (point.weirdness() + COORD_BIAS));
    }

    public Object search(Climate.TargetPoint point, Object previous) {
        int[] rows = this.bounds;
        if (rows.length == STRIDE) {
            return this.leaves[0]; // Vanilla doesn't score a root that's a leaf.
        }

        int temperature = (int) point.temperature();
        int humidity = (int) point.humidity();
        int continentalness = (int) point.continentalness();
        int erosion = (int) point.erosion();
        int depth = (int) point.depth();
        int weirdness = (int) point.weirdness();
        Object best = previous;
        long bestCost = Long.MAX_VALUE;
        if (previous != null) {
            Climate.Parameter[] p = ClimateTreeAccess.parameters(previous);
            bestCost = square(p[0].distance(temperature)) + square(p[1].distance(humidity))
                    + square(p[2].distance(continentalness)) + square(p[3].distance(erosion))
                    + square(p[4].distance(depth)) + square(p[5].distance(weirdness))
                    + square(p[6].distance(0));
            if (bestCost == 0) {
                return previous;
            }
        }

        // Independent minima of the depth and offset projections give a global floor.
        // Unlike zero alone, this also applies between the disjoint vanilla depth bands.
        long floor = this.minOffsetCost + this.depthCost(depth);
        if (bestCost == floor) {
            return best;
        }
        for (int row = STRIDE; row < rows.length;) {
            int end = rows[row + END];
            long cost = square(rows[row + OFFSET]) + axisCost(rows, row + DEPTH, depth)
                    + axisCost(rows, row + WEIRDNESS, weirdness) + axisCost(rows, row + CONTINENTALNESS, continentalness);
            if (cost < bestCost) {
                cost += axisCost(rows, row + TEMPERATURE, temperature) + axisCost(rows, row + HUMIDITY, humidity)
                        + axisCost(rows, row + EROSION, erosion);
                if (cost < bestCost) {
                    int next = row + STRIDE;
                    if (end == next) {
                        best = this.leaves[row / STRIDE];
                        if (cost == floor) {
                            return best;
                        }
                        bestCost = cost;
                    }
                    row = next;
                    continue;
                }
            }
            row = end;
        }
        return best;
    }

    private long depthCost(int depth) {
        // An exclusive singleton has upper == lower - 1. On either side its
        // distance is to that side's endpoint, just as for a nonempty interval.
        long[] spans = this.depthSpans;
        long first = spans[0];
        int previousMax = (int) first;
        if (depth <= previousMax) {
            return square(Math.max((int) (first >> 32) - depth, 0));
        }
        for (int i = 1; i < spans.length; i++) {
            long span = spans[i];
            int min = (int) (span >> 32);
            if (depth < min) {
                return square(Math.min(depth - previousMax, min - depth));
            }
            previousMax = (int) span;
            if (depth <= previousMax) {
                return 0;
            }
        }
        return square(depth - previousMax);
    }

    private static long axisCost(int[] bounds, int offset, int coord) {
        return square(distance(bounds[offset], bounds[offset + 1], coord));
    }

    private static int distance(int min, int max, int coord) {
        return Math.max(0, Math.max(min - coord, coord - max));
    }

    private static long square(long value) {
        return value * value;
    }

    private static boolean fits(long biased) {
        return biased >>> 30 == 0;
    }

    private static long span(int min, int max) {
        return ((long) min << 32) | Integer.toUnsignedLong(max);
    }

    private static final class Builder {
        private final int[] bounds;
        private final Object[] leaves;
        private final long[] depths;
        private int nextRow;
        private int depthCount;
        private int minOffset = Integer.MAX_VALUE;

        Builder(int size) {
            this.bounds = new int[size * STRIDE];
            this.leaves = new Object[size];
            this.depths = new long[size];
        }

        boolean append(Object node) {
            int row = this.nextRow;
            this.nextRow += STRIDE;
            Climate.Parameter[] parameters = ClimateTreeAccess.parameters(node);
            if (parameters.length != 7) {
                return false;
            }
            for (int axis = 0; axis < 7; axis++) {
                Climate.Parameter parameter = parameters[axis];
                long min = parameter.min();
                long max = parameter.max();
                if (min > max || !fits((min + COORD_BIAS) | (max + COORD_BIAS))) {
                    return false;
                }
                int offset = row + (axis << 1);
                if (axis == 6) {
                    this.bounds[offset] = (int) parameter.distance(0L);
                } else {
                    this.bounds[offset] = (int) min;
                    // Vanilla scores max at distance 0 in 26.1.2 and 1 in 26.4.
                    // Normalize to the last integer before the upper penalty starts.
                    this.bounds[offset + 1] = (int) (max - parameter.distance(max));
                }
            }
            if (ClimateTreeAccess.isLeaf(node)) {
                this.leaves[row / STRIDE] = node;
                this.depths[this.depthCount++] = span(this.bounds[row + DEPTH], this.bounds[row + DEPTH + 1]);
                this.minOffset = Math.min(this.minOffset, this.bounds[row + OFFSET]);
            } else if (ClimateTreeAccess.isBranch(node)) {
                for (Object child : ClimateTreeAccess.children(node)) {
                    if (!this.append(child)) {
                        return false;
                    }
                }
            } else {
                return false;
            }
            this.bounds[row + END] = this.nextRow;
            return true;
        }

        PackedClimateTree finish() {
            long[] depths = this.depths;
            Arrays.sort(depths, 0, this.depthCount);
            int merged = 0;
            for (int i = 0; i < this.depthCount; i++) {
                long next = depths[i];
                int min = (int) (next >> 32);
                if (merged != 0 && min <= (int) depths[merged - 1] + 1) {
                    long last = depths[merged - 1];
                    depths[merged - 1] = span((int) (last >> 32), Math.max((int) last, (int) next));
                } else {
                    depths[merged++] = next;
                }
            }
            return new PackedClimateTree(this.bounds, this.leaves, Arrays.copyOf(depths, merged), square(this.minOffset));
        }
    }
}
