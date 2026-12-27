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

package com.ishland.c2me.opts.worldgen.vanilla.common.ore;

import com.ishland.c2me.base.common.theinterface.INativeOreColumns;
import com.ishland.c2me.base.common.util.WorldgenMixins;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.ChunkSectionCache;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.gen.feature.OreFeature;
import net.minecraft.world.gen.feature.util.BlockReplacement;

import java.util.Arrays;
import java.util.List;

/** Vanilla's ore vein, with the same draws and writes, without its per-block iterators and section keys. */
public final class OreKernel {
    private static final int MAX_SIZE = 64;
    private static final int MIN_NATIVE_SIZE = 17;
    // 2 * (ceil(MAX_SIZE / 8) + ceil(MAX_SIZE / 16 + 0.5)).
    private static final int MAX_GRID = 26;
    // Replaces generateVeinPart and its section cache. The region is asked what it may write as vanilla asks it,
    // and sections are read and written through their own methods.
    private static final boolean PLAIN = WorldgenMixins.unmodified(OreFeature.class, "generateVeinPart",
            "shouldGenerate", "passesAirExposureRoll", "isExposedToAir", "isExposedTo",
            // Vanilla reads these fields directly; the kernel asks the getters.
            "getSize", "getTargets", "getDiscardChanceOnAirExposure")
            & WorldgenMixins.unmodified(ChunkRegion.class, "getSectionIndex", "getBottomY", "getHeight",
            "getTopYInclusive", "countVerticalSections")
            & WorldgenMixins.unmodified(ChunkSectionCache.class, BlockReplacement.class);
    private static final boolean PLAIN_GEOMETRY = WorldgenMixins.unmodified(MathHelper.class,
            "lerp", "sin", "magnitude", "square", "floor", "ceil");
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final ThreadLocal<Slot> POOL = ThreadLocal.withInitial(Slot::new);

    private OreKernel() {}

    public static boolean supports(OreFeature feature, StructureWorldAccess world, int width) {
        return PLAIN && feature.getClass() == OreFeature.class && world.getClass() == ChunkRegion.class
                && feature.getSize() > 0 && feature.getSize() <= MAX_SIZE && width > 0 && width <= MAX_GRID;
    }

    public static boolean place(OreFeature feature, StructureWorldAccess world, Random random,
                                double startX, double endX, double startZ, double endZ, double startY, double endY,
                                int x, int z, int width) {
        Slot slot = Thread.currentThread().isVirtual() ? new Slot() : POOL.get();
        Scratch scratch = slot.free;
        // A nested placement must not see this one's scratch.
        slot.free = null;
        if (scratch == null) scratch = new Scratch();
        try {
            int size = feature.getSize();
            INativeOreColumns raster = PLAIN_GEOMETRY && size >= MIN_NATIVE_SIZE
                    && feature instanceof INativeOreColumns candidate && candidate.c2me$hasOreColumns()
                    && centersFit(x, z, width, startX, endX, startZ, endZ, startY, endY) ? candidate : null;
            double maxRadius = Double.POSITIVE_INFINITY;
            if (raster == null) {
                spheres(scratch.spheres, size, random, startX, endX, startZ, endZ, startY, endY);
            } else {
                maxRadius = prepareSpheres(scratch.spheres, size, random, startX, endX, startZ, endZ, startY, endY);
            }
            int lowest = world.getBottomY(), highest = world.getTopYInclusive();
            long bounds = raster != null && maxRadius <= size / 16.0 + 0.5
                    ? raster.c2me$oreColumns(scratch.spheres, scratch.low, scratch.high, size, lowest, highest, x, z, width)
                    : INativeOreColumns.UNAVAILABLE;
            if (bounds == INativeOreColumns.UNAVAILABLE) {
                columns(scratch, size, lowest, highest, x, z, width);
            } else {
                scratch.minY = (int) (bounds >> 32);
                scratch.maxY = (int) bounds;
            }
            return scratch.minY <= scratch.maxY && write(feature, world, random, scratch, x, z, width);
        } finally {
            scratch.unlock();
            slot.free = scratch;
        }
    }

    private static void spheres(double[] data, int size, Random random, double startX, double endX,
                                double startZ, double endZ, double startY, double endY) {
        double maxRadius = 0.0;
        for (int i = 0; i < size; i++) {
            float step = (float) i / size;
            double xx = MathHelper.lerp(step, startX, endX);
            double yy = MathHelper.lerp(step, startY, endY);
            double zz = MathHelper.lerp(step, startZ, endZ);
            double ss = random.nextDouble() * size / 16.0;
            double r = ((MathHelper.sin((float) Math.PI * step) + 1.0F) * ss + 1.0) / 2.0;
            data[i * 4] = xx;
            data[i * 4 + 1] = yy;
            data[i * 4 + 2] = zz;
            data[i * 4 + 3] = r;
            maxRadius = Math.max(maxRadius, r);
        }

        double stepDist = MathHelper.magnitude(endX - startX, endY - startY, endZ - startZ) / size;
        removeContained(data, size, stepDist, maxRadius);
    }

    private static boolean centersFit(int x, int z, int width, double startX, double endX,
                                      double startZ, double endZ, double startY, double endY) {
        // Keep native integer conversions in range, including the radius and edge padding.
        int limit = 1 << 30;
        return x >= -limit && x <= limit && z >= -limit && z <= limit
                && startX >= x && startX <= x + width - 1 && endX >= x && endX <= x + width - 1
                && startZ >= z && startZ <= z + width - 1 && endZ >= z && endZ <= z + width - 1
                && startY >= -limit && startY <= limit && endY >= -limit && endY <= limit;
    }

    private static double prepareSpheres(double[] data, int size, Random random, double startX, double endX,
                                         double startZ, double endZ, double startY, double endY) {
        Steps steps = NativeSteps.BY_SIZE[size];
        double maxRadius = 0.0;
        for (int i = 0; i < size; i++) {
            double sample = random.nextDouble() * size / 16.0;
            double radius = (steps.sineFactors[i] * sample + 1.0) / 2.0;
            data[i * 4 + 3] = radius;
            maxRadius = Math.max(maxRadius, radius);
        }

        // The arguments arrive as X/Z/Y, but vanilla sums squares in X/Y/Z order.
        // The strict containment test does not need any of the interpolated centers.
        double stepDist = MathHelper.magnitude(endX - startX, endY - startY, endZ - startZ) / size;
        removeContained(data, size, stepDist, maxRadius);
        for (int i = 0; i < size; i++) {
            if (data[i * 4 + 3] < 0.0) continue;
            float step = steps.fractions[i];
            data[i * 4] = MathHelper.lerp(step, startX, endX);
            data[i * 4 + 1] = MathHelper.lerp(step, startY, endY);
            data[i * 4 + 2] = MathHelper.lerp(step, startZ, endZ);
        }
        return maxRadius;
    }

    private record Steps(float[] fractions, float[] sineFactors) {}

    private static final class NativeSteps {
        static final Steps[] BY_SIZE = build();

        private static Steps[] build() {
            Steps[] result = new Steps[MAX_SIZE + 1];
            for (int size = MIN_NATIVE_SIZE; size <= MAX_SIZE; size++) {
                float[] fractions = new float[size], sineFactors = new float[size];
                for (int i = 0; i < size; i++) {
                    float step = (float) i / size;
                    fractions[i] = step;
                    sineFactors[i] = MathHelper.sin((float) Math.PI * step) + 1.0F;
                }
                result[size] = new Steps(fractions, sineFactors);
            }
            return result;
        }
    }

    private static void removeContained(double[] data, int size, double stepDist, double maxRadius) {
        for (int i = 0; i < size - 1; i++) {
            double radius = data[i * 4 + 3];
            if (radius <= 0.0) continue;
            for (int j = i + 1; j < size; j++) {
                double otherRadius = data[j * 4 + 3];
                if (otherRadius <= 0.0) continue;
                double dist = (j - i) * stepDist;
                double dr = radius - otherRadius;
                if (dr * dr > dist * dist) {
                    if (!(dr > 0.0)) {
                        data[i * 4 + 3] = -1.0;
                        break;
                    }
                    data[j * 4 + 3] = -1.0;
                }
                if (dist > maxRadius) break;
            }
        }
    }

    private static void columns(Scratch scratch, int size, int lowest, int highest, int x, int z, int width) {
        double[] data = scratch.spheres;
        int[] low = scratch.low, high = scratch.high;
        Arrays.fill(low, 0, width * width, Integer.MAX_VALUE);
        Arrays.fill(high, 0, width * width, Integer.MIN_VALUE);
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        int gridMaxX = x + width - 1, gridMaxZ = z + width - 1;

        for (int i = 0; i < size; i++) {
            double r = data[i * 4 + 3];
            if (r < 0.0) continue;
            double rSq = MathHelper.square(r);
            double xx = data[i * 4];
            double yy = data[i * 4 + 1];
            double zz = data[i * 4 + 2];
            int xMin = Math.max(MathHelper.floor(xx - r), x);
            int zMin = Math.max(MathHelper.floor(zz - r), z);
            int xMax = Math.clamp(MathHelper.floor(xx + r), xMin, gridMaxX);
            int zMax = Math.clamp(MathHelper.floor(zz + r), zMin, gridMaxZ);
            // Vanilla bounds enclose block corners, but the test uses block centres. A centre strictly
            // outside the rounded centre -/+ r cannot leave a positive remainder, so skip those edges.
            if (xMin < gridMaxX && xMin + 0.5 < xx - r) xMin++;
            if (zMin < gridMaxZ && zMin + 0.5 < zz - r) zMin++;
            if (xMax > xMin && xMax + 0.5 > xx + r) xMax--;
            if (zMax > zMin && zMax + 0.5 > zz + r) zMax--;
            minY = Math.min(minY, Math.max(MathHelper.floor(yy - r) - 1, lowest));
            maxY = Math.max(maxY, Math.min(MathHelper.ceil(yy + r) + 1, highest));

            for (int cx = xMin; cx <= xMax; cx++) {
                double dx = cx + 0.5 - xx;
                double remainingAfterX = rSq - dx * dx;
                if (remainingAfterX <= 0.0) continue;
                int row = (cx - x) * width - z;
                for (int cz = zMin; cz <= zMax; cz++) {
                    double dz = cz + 0.5 - zz;
                    double remaining = remainingAfterX - dz * dz;
                    if (remaining <= 0.0) continue;
                    double halfSpan = Math.sqrt(remaining);
                    int yLow = Math.max(MathHelper.floor(yy - 0.5 - halfSpan) + 1, lowest);
                    int yHigh = Math.min(MathHelper.ceil(yy - 0.5 + halfSpan) - 1, highest);
                    if (yLow > yHigh) continue;
                    int index = row + cz;
                    low[index] = Math.min(low[index], yLow);
                    high[index] = Math.max(high[index], yHigh);
                }
            }
        }
        scratch.minY = minY;
        scratch.maxY = maxY;
    }

    private static boolean write(OreFeature feature, StructureWorldAccess world, Random random, Scratch scratch,
                                 int x, int z, int width) {
        List<BlockReplacement> targets = feature.getTargets();
        float discard = feature.getDiscardChanceOnAirExposure();
        BlockState rockOutput = RockSpans.output(targets, discard);
        boolean placed = false;
        // Air checks look one block past the vein on every side.
        scratch.open(world, x - 1, scratch.minY - 1, z - 1, x + width, scratch.maxY + 1, z + width);
        BlockPos.Mutable pos = new BlockPos.Mutable();

        for (int gridX = 0; gridX < width; gridX++) {
            int blockX = x + gridX;
            for (int gridZ = 0; gridZ < width; gridZ++) {
                int yMin = scratch.low[gridX * width + gridZ];
                if (yMin == Integer.MAX_VALUE) continue;
                int yMax = scratch.high[gridX * width + gridZ];
                int blockZ = z + gridZ;
                boolean wholeColumn = world.isValidForSetBlock(pos.set(blockX, yMin, blockZ))
                        && (yMax == yMin || world.isValidForSetBlock(pos.set(blockX, yMax, blockZ)));
                ChunkSection section = null;
                int sectionY = 0;

                for (int y = yMin; y <= yMax; y++) {
                    pos.set(blockX, y, blockZ);
                    if (!wholeColumn && !world.isValidForSetBlock(pos)) continue;
                    if (section == null || y >> 4 != sectionY) {
                        sectionY = y >> 4;
                        section = scratch.section(blockX >> 4, sectionY, blockZ >> 4);
                        if (section == null) continue;
                        if (rockOutput != null && wholeColumn) {
                            var container = RockSpans.container(section);
                            if (container != null) {
                                int top = Math.min(yMax, y | 15);
                                placed |= RockSpans.write(section, container, blockX & 15, blockZ & 15,
                                        y & 15, top & 15, rockOutput);
                                y = top;
                                continue;
                            }
                        }
                    }
                    BlockState state = section.getBlockState(blockX & 15, y & 15, blockZ & 15);
                    BlockReplacement match = match(targets, state, pos, random);
                    if (match == null) continue;
                    boolean passes = discard <= 0.0F || !(discard >= 1.0F) && random.nextFloat() >= discard;
                    if (passes || !scratch.exposedToAir(section, blockX, y, blockZ)) {
                        section.setBlockState(blockX & 15, y & 15, blockZ & 15, match.state(), false);
                        placed = true;
                    }
                }
            }
        }
        return placed;
    }

    private static BlockReplacement match(List<BlockReplacement> targets, BlockState state, BlockPos pos, Random random) {
        for (int i = 0, size = targets.size(); i < size; i++) {
            BlockReplacement target = targets.get(i);
            if (target.target().test(state, pos, random)) return target;
        }
        return null;
    }

    private static final class Slot {
        private Scratch free;
    }

    /** Vein geometry, and the sections locked for the vein being written. */
    private static final class Scratch {
        final double[] spheres = new double[MAX_SIZE * 4];
        // The rasterizer masks up to three lanes past the end of the last row.
        final int[] low = new int[MAX_GRID * MAX_GRID + 3];
        final int[] high = new int[MAX_GRID * MAX_GRID + 3];
        // A bound on the column spans, for sizing the section table.
        int minY, maxY;

        private StructureWorldAccess world;
        private ChunkSection[] sections = new ChunkSection[36];
        private int[] locked = new int[36];
        private int lockedCount;
        private int originX, originY, originZ, sizeX, sizeZ, bottomSection, sectionCount;

        void open(StructureWorldAccess world, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
            this.world = world;
            originX = minX >> 4;
            originY = minY >> 4;
            originZ = minZ >> 4;
            sizeX = (maxX >> 4) - originX + 1;
            sizeZ = (maxZ >> 4) - originZ + 1;
            bottomSection = world.getBottomY() >> 4;
            sectionCount = world.countVerticalSections();
            int slots = sizeX * sizeZ * ((maxY >> 4) - originY + 1);
            if (slots > sections.length) {
                sections = new ChunkSection[slots];
                locked = new int[slots];
            }
        }

        /** The locked section, or null outside the build height. */
        ChunkSection section(int sectionX, int sectionY, int sectionZ) {
            int index = sectionY - bottomSection;
            if (index < 0 || index >= sectionCount) return null;
            int slot = ((sectionY - originY) * sizeZ + (sectionZ - originZ)) * sizeX + (sectionX - originX);
            ChunkSection section = sections[slot];
            if (section == null) {
                section = world.getChunk(sectionX, sectionZ).getSection(index);
                section.lock();
                sections[slot] = section;
                locked[lockedCount++] = slot;
            }
            return section;
        }

        boolean exposedToAir(ChunkSection current, int x, int y, int z) {
            for (Direction direction : DIRECTIONS) {
                int nx = x + direction.getOffsetX(), ny = y + direction.getOffsetY(), nz = z + direction.getOffsetZ();
                ChunkSection section = ((nx ^ x) | (ny ^ y) | (nz ^ z)) >>> 4 == 0
                        ? current : section(nx >> 4, ny >> 4, nz >> 4);
                BlockState state = section == null ? Blocks.AIR.getDefaultState()
                        : section.getBlockState(nx & 15, ny & 15, nz & 15);
                if (state.isAir()) return true;
            }
            return false;
        }

        void unlock() {
            while (lockedCount > 0) {
                int slot = locked[--lockedCount];
                sections[slot].unlock();
                sections[slot] = null;
            }
            world = null;
        }
    }
}
