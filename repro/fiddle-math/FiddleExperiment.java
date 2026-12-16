// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.general.common.fiddle;

import java.util.ArrayList;
import java.util.SplittableRandom;
import net.minecraft.world.level.biome.BiomeManager;

public final class FiddleExperiment extends BiomeManager {
    private static final int CHUNKS = 24;
    private static volatile long sink;

    private FiddleExperiment() {
        super(null, 0L);
    }

    private record Cell(double[] fiddle, int base, int ySize, int startX, int startY, int startZ,
                        int width, int height, int depth) {
    }

    @FunctionalInterface
    private interface Column {
        int winners(double[] fiddle, int base, int ySize, double x, double y, double z, boolean full);
    }

    private static final Column BASELINE = CachedBiomeFiddleV5::nearestColumn;
    private static final Column CANDIDATE = CachedBiomeFiddle::nearestColumn;

    private static double[] fill(long seed, int x0, int y0, int z0, int ySize) {
        final double[] result = new double[6 * 6 * ySize * 3];
        for (int x = 0; x < 6; x++) {
            for (int z = 0; z < 6; z++) {
                for (int y = 0; y < ySize; y++) {
                    final int i = 3 * ((x * 6 + z) * ySize + y);
                    long state = prepareFiddleSeed(seed, x0 + x, y0 + y, z0 + z);
                    result[i] = getFiddle(state);
                    state = nextFiddleSeed(seed, state);
                    result[i + 1] = getFiddle(state);
                    state = nextFiddleSeed(seed, state);
                    result[i + 2] = getFiddle(state);
                }
            }
        }
        return result;
    }

    private static int start(int cell) {
        return cell == 0 ? 2 : 0;
    }

    private static int size(int cell) {
        return cell == 0 || cell == 4 ? 2 : 4;
    }

    private static Cell[] corpus(long entropy, int chunks) {
        final SplittableRandom random = new SplittableRandom(entropy);
        final ArrayList<Cell> cells = new ArrayList<>();
        for (int chunk = 0; chunk < chunks; chunk++) {
            final int sections = chunk % 8 == 7 ? 16 : 24;
            final int ySize = sections * 4 + 2;
            final int x0 = 4 * random.nextInt(-8192, 8192) - 1;
            final int y0 = sections == 24 ? -17 : -1;
            final int z0 = 4 * random.nextInt(-8192, 8192) - 1;
            final double[] fiddle = fill(random.nextLong(), x0, y0, z0, ySize);
            final int middleSection = random.nextInt(1, sections - 2);
            // Mirror cell and column order in CachedChunkBiomeResolver.fillUpscaledBiomes.
            // Sample nonuniform cells independently of their fiddle values, with an edge
            // section and a vertically contiguous run per chunk.
            for (int section : new int[]{0, middleSection, middleSection + 1, sections - 1}) {
                for (int x = 0; x < 5; x++) {
                    for (int z = 0; z < 5; z++) {
                        for (int y = 0; y < 5; y++) {
                            if (random.nextInt(4) == 0) continue;
                            final int base = (x * 6 + z) * ySize + section * 4 + y;
                            cells.add(new Cell(fiddle, base, ySize, start(x), start(y), start(z), size(x), size(y), size(z)));
                        }
                    }
                }
            }
        }
        return cells.toArray(Cell[]::new);
    }

    // Independent scalar oracle for 26.4 CachedChunkBiomeResolver.getBiome/getFiddledDistance.
    private static int oracle(double[] a, int base, int ySize, double x, double y, double z) {
        int winner = 0;
        double best = Double.POSITIVE_INFINITY;
        for (int corner = 0; corner < 8; corner++) {
            final boolean x0 = (corner & 4) == 0;
            final boolean y0 = (corner & 2) == 0;
            final boolean z0 = (corner & 1) == 0;
            final int i = 3 * (base + (x0 ? 0 : ySize * 6) + (y0 ? 0 : 1) + (z0 ? 0 : ySize));
            final double dx = (x0 ? x : x - 1.0) + a[i];
            final double dy = (y0 ? y : y - 1.0) + a[i + 1];
            final double dz = (z0 ? z : z - 1.0) + a[i + 2];
            final double distance = (dx * dx + dy * dy) + dz * dz;
            if (distance < best) {
                winner = corner;
                best = distance;
            }
        }
        return winner;
    }

    private static long parity(Cell[] cells) {
        long blocks = 0;
        for (Cell c : cells) {
            for (int x = c.startX; x < c.startX + c.width; x++) {
                for (int z = c.startZ; z < c.startZ + c.depth; z++) {
                    final double dx = x * 0.25;
                    final double dy = c.startY * 0.25;
                    final double dz = z * 0.25;
                    final boolean full = c.height == 4;
                    final int baseline = BASELINE.winners(c.fiddle, c.base, c.ySize, dx, dy, dz, full);
                    final int candidate = CANDIDATE.winners(c.fiddle, c.base, c.ySize, dx, dy, dz, full);
                    int expected = 0;
                    for (int iy = 0; iy < c.height; iy++) {
                        expected |= oracle(c.fiddle, c.base, c.ySize, dx, dy + iy * 0.25, dz) << (3 * iy);
                        blocks++;
                    }
                    if (baseline != expected || candidate != expected) {
                        throw new AssertionError("base=%d x=%d y=%d z=%d height=%d expected=%x baseline=%x candidate=%x"
                                .formatted(c.base, x, c.startY, z, c.height, expected, baseline, candidate));
                    }
                }
            }
        }
        return blocks;
    }

    private static long traversal(Cell[] cells, Column method) {
        long checksum = 0;
        for (Cell c : cells) {
            for (int x = c.startX; x < c.startX + c.width; x++) {
                for (int z = c.startZ; z < c.startZ + c.depth; z++) {
                    checksum += method.winners(c.fiddle, c.base, c.ySize, x * 0.25, c.startY * 0.25, z * 0.25, c.height == 4);
                }
            }
        }
        return checksum;
    }

    private static double time(Cell[] cells, Column method, int n, int columns, long checksum) {
        long sum = 0;
        final long start = System.nanoTime();
        for (int i = 0; i < n; i++) sum += traversal(cells, method);
        final long elapsed = System.nanoTime() - start;
        sink = sum;
        if (sink != checksum * n) throw new AssertionError("timed checksum mismatch");
        return (double) elapsed / (n * columns);
    }

    public static void main(String[] args) {
        final long entropy = args.length == 0 ? 913650535324L : Long.parseLong(args[0]);
        final boolean reverse = args.length > 1 && args[1].equals("reverse");
        final Cell[] cells = corpus(entropy, CHUNKS);
        long checked = parity(cells) + parity(corpus(~entropy, CHUNKS));
        // Zero scores, equal distances, and the legal lower/upper jitter extremes.
        final double[] zero = new double[6 * 6 * 6 * 3];
        final double[] extremes = new double[zero.length];
        for (int i = 0; i < extremes.length; i++) {
            extremes[i] = getFiddle(((i & 1) * 1023L) << 24);
        }
        for (double[] a : new double[][]{zero, extremes}) {
            checked += parity(new Cell[]{new Cell(a, 172, 6, 0, 0, 0, 4, 4, 4),
                    new Cell(a, 0, 6, 2, 2, 2, 2, 2, 2)});
        }
        if (oracle(zero, 172, 6, 0.5, 0.5, 0.5) != 0) throw new AssertionError("eight-way tie");
        if (oracle(zero, 172, 6, 0.75, 0.75, 0.5) != 6) throw new AssertionError("late tie");
        // At the center, corners 0 and 7 have the same real distance (their
        // squared axis terms are permuted), but 7 wins by one floating-point ULP.
        final double[] nearTie = zero.clone();
        nearTie[0] = getFiddle(40L << 24);
        nearTie[1] = getFiddle(110L << 24);
        nearTie[2] = getFiddle(252L << 24);
        final int opposite = 3 * (6 * 6 + 6 + 1);
        nearTie[opposite] = -nearTie[2];
        nearTie[opposite + 1] = -nearTie[1];
        nearTie[opposite + 2] = -nearTie[0];
        if (oracle(nearTie, 0, 6, 0.5, 0.5, 0.5) != 7) throw new AssertionError("rounded tie");
        checked += parity(new Cell[]{new Cell(nearTie, 0, 6, 0, 0, 0, 4, 4, 4)});
        if (args.length > 1 && args[1].equals("parity")) {
            System.out.printf("Parity: %,d block winners%n", checked);
            return;
        }

        final int columns = java.util.Arrays.stream(cells).mapToInt(c -> c.width * c.depth).sum();
        final long checksum = traversal(cells, BASELINE);
        if (checksum != traversal(cells, CANDIDATE)) throw new AssertionError("checksum mismatch");
        System.out.printf("Parity: %,d winners; %,d cells, %,d columns per traversal; ns/column%n", checked, cells.length, columns);
        System.out.println("        baseline   candidate");
        for (int round = -6; round < 6; round++) {
            final int traversals = round < 0 ? 6 : 12;
            final double baseline;
            final double candidate;
            if (((round & 1) == 1) ^ reverse) {
                candidate = time(cells, CANDIDATE, traversals, columns, checksum);
                baseline = time(cells, BASELINE, traversals, columns, checksum);
            } else {
                baseline = time(cells, BASELINE, traversals, columns, checksum);
                candidate = time(cells, CANDIDATE, traversals, columns, checksum);
            }
            System.out.printf("%s %9.3f   %9.3f%n", round < 0 ? "warmup " : "measure", baseline, candidate);
        }
        System.out.println("checksum=" + checksum);
    }
}
