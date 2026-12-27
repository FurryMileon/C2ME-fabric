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

package com.ishland.c2me.opts.worldgen.vanilla.common.structure_weight_sampler;

import com.ishland.c2me.opts.worldgen.vanilla.mixin.structure_weight_sampler.BeardContributions;
import com.ishland.c2me.base.common.util.WorldgenMixins;
import net.minecraft.structure.JigsawJunction;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.StructureTerrainAdaptation;
import net.minecraft.world.gen.StructureWeightSampler;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;

import java.util.Arrays;
import java.util.List;

/** Accumulate one structure at a time, preserving the original order at each sample. */
public final class StructureSupport {
    private StructureSupport() {}

    private static final Class<?> SMALL = List.of(0).getClass();
    private static final Class<?> LARGE = List.of().getClass();
    private static final boolean PLAIN_PARTS = WorldgenMixins.unmodified(BlockBox.class, JigsawJunction.class);
    // What builds the sampler is not named: the kernel reads the object it left, as vanilla does.
    private static final boolean DIRECT = PLAIN_PARTS && WorldgenMixins.unmodified(StructureWeightSampler.class,
            "fill", "sample", "getMagnitudeWeight", "getStructureWeight", "<clinit>");
    // Otherwise, mods that add their own supports around the per-block method keep vanilla's loop, and only
    // the body of that method is answered from sums made here.
    private static final boolean WRAPPED = !DIRECT && PLAIN_PARTS
            && WorldgenMixins.onlyWrapped(StructureWeightSampler.class, "sample")
            && WorldgenMixins.unmodified(StructureWeightSampler.class, "getMagnitudeWeight", "getStructureWeight",
            "<clinit>");
    // Only cache calls to the original numeric helpers. A foreign accessor may expose the
    // weight table for mutation even if no vanilla method was replaced.
    private static final boolean TABLES = DIRECT && WorldgenMixins.unmodifiedIncludingAdditions(StructureWeightSampler.class)
            && WorldgenMixins.unmodified(MathHelper.class, "squaredMagnitude", "fastInverseSqrt", "sqrt");
    private static final ThreadLocal<float[]> SPARE = new ThreadLocal<>();

    private static boolean snapshot(List<?> list) {
        return list.getClass() == SMALL || list.getClass() == LARGE;
    }

    // Leave ample room for signed differences, ground deltas and kernel radii.
    private static boolean safe(int n) { return n >= -(1 << 27) && n <= (1 << 27); }

    private static boolean vanillaBox(BlockBox b) {
        return b.getClass() == BlockBox.class && safe(b.getMinX()) && safe(b.getMaxX()) && safe(b.getMinY())
                && safe(b.getMaxY()) && safe(b.getMinZ()) && safe(b.getMaxZ());
    }

    public static boolean fill(SampleBuffer out, SamplingRegion v, BlockBox box, List<StructureWeightSampler.Piece> pieces,
                               List<JigsawJunction> junctions) {
        if (!DIRECT || (out.getClass() != SampleBuffer.class && out.getClass() != PooledSampleBuffer.class)
                || out.count() != v.getVolume() || !supports(v, box, pieces, junctions)) return false;
        accumulate(out.getElems(), v, box, pieces, junctions);
        return true;
    }

    /** The sums for the part of a volume inside the box, or null to let the per-block method compute them. */
    public static Prepared prepare(SamplingRegion v, BlockBox box, List<StructureWeightSampler.Piece> pieces,
                                   List<JigsawJunction> junctions) {
        if (!WRAPPED || box == null || !v.intersects(box) || !supports(v, box, pieces, junctions)) return null;
        int volume = v.getVolume();
        float[] values = SPARE.get();
        // A nested volume takes its own array.
        if (values == null || values.length < volume) values = new float[volume];
        else SPARE.set(null);
        Arrays.fill(values, 0, volume, 0.0f);
        accumulate(values, v, box, pieces, junctions);
        return new Prepared(v, box, values);
    }

    /** Sums made for one call of fill. Only the thread that made them reads them. */
    public static final class Prepared {
        private final Thread owner = Thread.currentThread();
        private final SamplingRegion volume;
        private final float[] values;
        private final int x0, x1, y0, y1, z0, z1;

        private Prepared(SamplingRegion v, BlockBox box, float[] values) {
            this.volume = v;
            this.values = values;
            this.x0 = Math.max(box.getMinX(), v.minBlockX());
            this.x1 = Math.min(box.getMaxX(), v.maxBlockX());
            this.y0 = Math.max(box.getMinY(), v.minBlockY());
            this.y1 = Math.min(box.getMaxY(), v.maxBlockY());
            this.z0 = Math.max(box.getMinZ(), v.minBlockZ());
            this.z1 = Math.min(box.getMaxZ(), v.maxBlockZ());
        }

        public boolean covers(int x, int y, int z) {
            return x >= x0 && x <= x1 && y >= y0 && y <= y1 && z >= z0 && z <= z1
                    && this.owner == Thread.currentThread();
        }

        public float value(int x, int y, int z) {
            return values[volume.getIndex(x - volume.minBlockX(), y - volume.minBlockY(), z - volume.minBlockZ())];
        }

        public void release() {
            if (!Thread.currentThread().isVirtual()) SPARE.set(values);
        }
    }

    private static boolean supports(SamplingRegion v, BlockBox box, List<StructureWeightSampler.Piece> pieces,
                                    List<JigsawJunction> junctions) {
        // Strided volumes round the first overlapping index down, even outside the box.
        if (v.stepBlockX() != 1 || v.stepBlockY() != 1 || v.stepBlockZ() != 1
                || v.sizeX() <= 0 || v.sizeX() > 256 || v.sizeZ() <= 0 || v.sizeZ() > 256
                || v.sizeY() <= 0 || v.sizeY() > 4096
                || !safe(v.minBlockX()) || !safe(v.minBlockY()) || !safe(v.minBlockZ()) || !vanillaBox(box)
                || !snapshot(pieces) || !snapshot(junctions)) return false;
        for (int i = 0; i < pieces.size(); ++i) {
            var p = pieces.get(i);
            if (!vanillaBox(p.box()) || !safe(p.groundLevelDelta())) return false;
        }
        for (int i = 0; i < junctions.size(); ++i) {
            var j = junctions.get(i);
            if (j.getClass() != JigsawJunction.class || !safe(j.getSourceX()) || !safe(j.getSourceGroundY())
                    || !safe(j.getSourceZ())) return false;
        }
        return true;
    }

    private static final class Weights {
        // Keep the game's rounded, scaled contributions, not sums. Each clipped
        // column is then a contiguous vector addition, still in encounter order.
        static final float[] JUNCTION = new float[24 * 24 * 24];
        static final float[] THIN = new float[12 * 12 * 24];
        static final float[] BURY = new float[6 * 6 * 24];
        static final float[] SHELL = new float[12 * 12 * 12];
        static final byte[] RADIUS = new byte[144];

        static {
            for (int x = -12; x < 12; x++) {
                for (int z = -12; z < 12; z++) {
                    for (int y = -12; y < 12; y++) {
                        float beard = BeardContributions.beard(x, y, z, y);
                        JUNCTION[((x + 12) * 24 + z + 12) * 24 + y + 12] = beard * 0.4f;
                        if (x < 0 || z < 0) continue;
                        THIN[(x * 12 + z) * 24 + y + 12] = beard * 0.8f;
                        if (x < 6 && z < 6) BURY[(x * 6 + z) * 24 + y + 12] = BeardContributions.bury(x, y * 0.5f, z);
                        if (y >= 0) SHELL[(x * 12 + z) * 12 + y] =
                                BeardContributions.bury(x * 0.5f, y * 0.5f, z * 0.5f) * 0.8f;
                    }
                }
            }
            // In half-block units the strict support test is horizontal² + dy² < 144.
            for (int r2 = 0; r2 < 144; r2++) RADIUS[r2] = (byte) Math.sqrt(143 - r2);
        }
    }

    private static void addSpan(float[] dst, int offset, float[] weights, int start, int count) {
        if (count == 24) {
            for (int i = 0; i < 24; i++) dst[offset + i] += weights[start + i];
        } else {
            for (int i = 0; i < count; i++) dst[offset + i] += weights[start + i];
        }
    }

    // Adds to values that are +0, in the order vanilla adds at each position.
    private static void accumulate(float[] dst, SamplingRegion v, BlockBox box,
                                   List<StructureWeightSampler.Piece> pieces, List<JigsawJunction> junctions) {
        int x0 = Math.max(box.getMinX(), v.minBlockX()), x1 = Math.min(box.getMaxX(), v.maxBlockX());
        int y0 = Math.max(box.getMinY(), v.minBlockY()), y1 = Math.min(box.getMaxY(), v.maxBlockY());
        int z0 = Math.max(box.getMinZ(), v.minBlockZ()), z1 = Math.min(box.getMaxZ(), v.maxBlockZ());
        // Do not coalesce duplicates: every piece, then every junction, contributes
        // one float addition. Omitted contributions are zero; each lane starts at +0.
        for (int i = 0; i < pieces.size(); ++i) {
            var p = pieces.get(i);
            var type = p.terrainAdjustment();
            if (type == StructureTerrainAdaptation.NONE) continue;
            BlockBox b = p.box();
            int ground = b.getMinY() + p.groundLevelDelta();
            boolean thin = type == StructureTerrainAdaptation.BEARD_THIN;
            boolean bury = type == StructureTerrainAdaptation.BURY;
            int floor = type == StructureTerrainAdaptation.ENCAPSULATE ? b.getMinY() : ground;
            int roof = thin || bury ? ground : b.getMaxY();
            int from = Math.max(y0, floor - (thin ? 12 : 11)), to = Math.min(y1, roof + 11);
            if (from > to) continue;
            // BURY uses radius 6 with half-height Y. ENCAPSULATE halves all
            // axes; both beard modes index the original [-12,11] kernel.
            int r = bury ? 5 : 11;
            int endX = Math.min(x1, b.getMaxX() + r), endZ = Math.min(z1, b.getMaxZ() + r);
            for (int x = Math.max(x0, b.getMinX() - r); x <= endX; x++) {
                int dx = distance(b.getMinX(), x, b.getMaxX());
                for (int z = Math.max(z0, b.getMinZ() - r); z <= endZ; z++) {
                    int dz = distance(b.getMinZ(), z, b.getMaxZ());
                    int start = from, end = to;
                    if (TABLES && (bury || type == StructureTerrainAdaptation.ENCAPSULATE)) {
                        int horizontal = dx * dx + dz * dz;
                        if (bury) horizontal *= 4;
                        if (horizontal >= 144) continue;
                        int radius = Weights.RADIUS[horizontal];
                        start = Math.max(start, floor - radius);
                        end = Math.min(end, roof + radius);
                        if (start > end) continue;
                    }
                    int index = v.getIndex(x - v.minBlockX(), start - v.minBlockY(), z - v.minBlockZ());
                    if (TABLES && (thin || bury)) {
                        int column = dx * (thin ? 12 : 6) + dz;
                        addSpan(dst, index, thin ? Weights.THIN : Weights.BURY,
                                column * 24 + start - ground + 12, end - start + 1);
                        continue;
                    }
                    if (TABLES && type == StructureTerrainAdaptation.ENCAPSULATE) {
                        int column = (dx * 12 + dz) * 12;
                        for (int y = start; y <= end; y++) dst[index++] += Weights.SHELL[column + distance(floor, y, roof)];
                        continue;
                    }
                    for (int y = start; y <= end; ++y) {
                        int h = y - ground;
                        int dy = thin || bury ? h : distance(floor, y, roof);
                        float weight = switch (type) {
                            case BURY -> BeardContributions.bury(dx, h * 0.5f, dz);
                            case ENCAPSULATE -> BeardContributions.bury(dx * 0.5f, dy * 0.5f, dz * 0.5f) * 0.8f;
                            case BEARD_BOX, BEARD_THIN -> BeardContributions.beard(dx, dy, dz, h) * 0.8f;
                            case NONE -> 0;
                        };
                        dst[index++] += weight;
                    }
                }
            }
        }
        for (int i = 0; i < junctions.size(); ++i) {
            var j = junctions.get(i);
            int cx = j.getSourceX(), cy = j.getSourceGroundY(), cz = j.getSourceZ();
            int from = Math.max(y0, cy - 12), to = Math.min(y1, cy + 11);
            if (from > to) continue;
            for (int x = Math.max(x0, cx - 12); x <= Math.min(x1, cx + 11); ++x) {
                for (int z = Math.max(z0, cz - 12); z <= Math.min(z1, cz + 11); ++z) {
                    int index = v.getIndex(x - v.minBlockX(), from - v.minBlockY(), z - v.minBlockZ());
                    if (TABLES) {
                        int column = (x - cx + 12) * 24 + z - cz + 12;
                        addSpan(dst, index, Weights.JUNCTION, column * 24 + from - cy + 12, to - from + 1);
                    } else {
                        for (int y = from; y <= to; ++y) {
                            dst[index++] += BeardContributions.beard(x - cx, y - cy, z - cz, y - cy) * 0.4f;
                        }
                    }
                }
            }
        }
    }

    private static int distance(int min, int pos, int max) {
        return Math.max(0, Math.max(min - pos, pos - max));
    }
}
