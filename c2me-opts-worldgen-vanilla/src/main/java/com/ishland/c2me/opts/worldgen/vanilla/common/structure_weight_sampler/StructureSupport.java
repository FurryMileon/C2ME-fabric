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
import net.minecraft.structure.JigsawJunction;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.StructureTerrainAdaptation;
import net.minecraft.world.gen.StructureWeightSampler;
import net.minecraft.world.gen.sampler.PooledSampleBuffer;
import net.minecraft.world.gen.sampler.SampleBuffer;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

import java.util.List;

/** Accumulate one structure at a time, preserving the original order at each sample. */
public final class StructureSupport {
    private StructureSupport() {}

    private static final Class<?> SMALL = List.of(0).getClass();
    private static final Class<?> LARGE = List.of().getClass();
    private static final boolean ALLOWED = vanilla(StructureWeightSampler.class) && vanilla(BlockBox.class) && vanilla(JigsawJunction.class);

    private static boolean vanilla(Class<?> type) {
        try {
            for (var method : type.getDeclaredMethods()) {
                MixinMerged origin = method.getDeclaredAnnotation(MixinMerged.class);
                if (origin == null) continue;
                String name = origin.mixin();
                if (!name.startsWith("com.ishland.c2me.opts.worldgen.vanilla.mixin.structure_weight_sampler.")
                        && !name.equals("com.ishland.c2me.base.mixin.access.IStructureWeightSampler")) return false;
            }
            return true;
        } catch (LinkageError | TypeNotPresentException unavailable) {
            return false;
        }
    }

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
        // Strided volumes round the first overlapping index down, even outside the box.
        if (!ALLOWED || v.stepBlockX() != 1 || v.stepBlockY() != 1 || v.stepBlockZ() != 1
                || v.sizeX() <= 0 || v.sizeX() > 256 || v.sizeZ() <= 0 || v.sizeZ() > 256
                || (out.getClass() != SampleBuffer.class && out.getClass() != PooledSampleBuffer.class)
                || v.sizeY() <= 0 || v.sizeY() > 4096 || out.count() != v.getVolume()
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
        float[] dst = out.getElems();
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
                    int index = v.getIndex(x - v.minBlockX(), from - v.minBlockY(), z - v.minBlockZ());
                    for (int y = from; y <= to; ++y) {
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
                    for (int y = from; y <= to; ++y) {
                        dst[index++] += BeardContributions.beard(x - cx, y - cy, z - cz, y - cy) * 0.4f;
                    }
                }
            }
        }
        return true;
    }

    private static int distance(int min, int pos, int max) {
        return Math.max(0, Math.max(min - pos, pos - max));
    }
}
