// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.support;

import com.ishland.c2me.opts.worldgen.kernels.support.mixin.BeardContributions;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

import java.util.List;

/** Accumulate one structure at a time, preserving the original order at each sample. */
public final class StructureSupport {
    private StructureSupport() {}

    private static final Class<?> SMALL = List.of(0).getClass();
    private static final Class<?> LARGE = List.of().getClass();
    private static final boolean ALLOWED = vanilla(Beardifier.class) && vanilla(BoundingBox.class) && vanilla(JigsawJunction.class);

    private static boolean vanilla(Class<?> type) {
        for (var method : type.getDeclaredMethods()) {
            MixinMerged origin = method.getDeclaredAnnotation(MixinMerged.class);
            if (origin == null) continue;
            String name = origin.mixin();
            if (!name.startsWith("com.ishland.c2me.opts.worldgen.kernels.support.mixin.")
                    && !name.equals("com.ishland.c2me.base.mixin.access.IStructureWeightSampler")) return false;
        }
        return true;
    }

    private static boolean snapshot(List<?> list) {
        return list.getClass() == SMALL || list.getClass() == LARGE;
    }

    // Leave ample room for signed differences, ground deltas and kernel radii.
    private static boolean safe(int n) { return n >= -(1 << 27) && n <= (1 << 27); }

    private static boolean vanillaBox(BoundingBox b) {
        return b.getClass() == BoundingBox.class && safe(b.minX()) && safe(b.maxX()) && safe(b.minY())
                && safe(b.maxY()) && safe(b.minZ()) && safe(b.maxZ());
    }

    public static boolean fill(DensityBuffer out, DensityVolume v, BoundingBox box, List<Beardifier.Rigid> pieces,
                               List<JigsawJunction> junctions) {
        // Strided volumes round the first overlapping index down, even outside the box.
        if (!ALLOWED || v.stepBlockX() != 1 || v.stepBlockY() != 1 || v.stepBlockZ() != 1
                || v.sizeX() <= 0 || v.sizeX() > 256 || v.sizeZ() <= 0 || v.sizeZ() > 256
                || (out.getClass() != DensityBuffer.class && out.getClass() != ScopedDensityBuffer.class)
                || v.sizeY() <= 0 || v.sizeY() > 4096 || out.size() != v.size()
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
        float[] dst = out.asArrayUnsafe();
        int x0 = Math.max(box.minX(), v.minBlockX()), x1 = Math.min(box.maxX(), v.maxBlockX());
        int y0 = Math.max(box.minY(), v.minBlockY()), y1 = Math.min(box.maxY(), v.maxBlockY());
        int z0 = Math.max(box.minZ(), v.minBlockZ()), z1 = Math.min(box.maxZ(), v.maxBlockZ());
        // Do not coalesce duplicates: every piece, then every junction, contributes
        // one float addition. Omitted contributions are zero; each lane starts at +0.
        for (int i = 0; i < pieces.size(); ++i) {
            var p = pieces.get(i);
            var type = p.terrainAdjustment();
            if (type == TerrainAdjustment.NONE) continue;
            BoundingBox b = p.box();
            int ground = b.minY() + p.groundLevelDelta();
            boolean thin = type == TerrainAdjustment.BEARD_THIN;
            boolean bury = type == TerrainAdjustment.BURY;
            int floor = type == TerrainAdjustment.ENCAPSULATE ? b.minY() : ground;
            int roof = thin || bury ? ground : b.maxY();
            int from = Math.max(y0, floor - (thin ? 12 : 11)), to = Math.min(y1, roof + 11);
            if (from > to) continue;
            // BURY uses radius 6 with half-height Y. ENCAPSULATE halves all
            // axes; both beard modes index the original [-12,11] kernel.
            int r = bury ? 5 : 11;
            int endX = Math.min(x1, b.maxX() + r), endZ = Math.min(z1, b.maxZ() + r);
            for (int x = Math.max(x0, b.minX() - r); x <= endX; x++) {
                int dx = distance(b.minX(), x, b.maxX());
                for (int z = Math.max(z0, b.minZ() - r); z <= endZ; z++) {
                    int dz = distance(b.minZ(), z, b.maxZ());
                    int index = v.indexUnchecked(x - v.minBlockX(), from - v.minBlockY(), z - v.minBlockZ());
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
                    int index = v.indexUnchecked(x - v.minBlockX(), from - v.minBlockY(), z - v.minBlockZ());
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
