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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.structure_weight_sampler;

import net.minecraft.structure.JigsawJunction;
import net.minecraft.util.math.BlockBox;
import net.minecraft.world.gen.StructureWeightSampler;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.SamplingContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(StructureWeightSampler.class)
public abstract class MixinStructureWeightSampler {

    @Shadow @Final private List<StructureWeightSampler.Piece> pieces;

    @Shadow @Final private List<JigsawJunction> junctions;

    @Shadow @Final private BlockBox boundingBox;

    @Shadow
    private static float getStructureWeight(int x, int y, int z, int yy) {
        throw new AbstractMethodError();
    }

    @Unique private static float[] c2me$thinWeights;

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void buildThinWeights(CallbackInfo ci) {
        // The vanilla kernel is ready only after class initialization. Use its exact
        // contribution including the half-block offset and approximate inverse sqrt.
        float[] weights = new float[24 * 24 * 24];
        int i = 0;
        for (int z = -12; z < 12; z++)
            for (int x = -12; x < 12; x++)
                for (int y = -12; y < 12; y++)
                    weights[i++] = getStructureWeight(x, y, z, y);
        c2me$thinWeights = weights;
    }

    @Unique
    private static float c2me$thinWeight(int x, int y, int z) {
        x += 12;
        y += 12;
        z += 12;
        if (x < 0 || x >= 24 || y < 0 || y >= 24 || z < 0 || z >= 24) return 0.0F;
        return c2me$thinWeights[(z * 24 + x) * 24 + y];
    }

    @Shadow
    private static float getMagnitudeWeight(float dx, float dy, float dz) {
        throw new UnsupportedOperationException("Implemented via mixin");
    }

    // Keep each voxel's exact sequence of float additions. Instead of testing the
    // entire structure at every voxel, visit only each piece's nonzero support.
    @Inject(method = "fill", at = @At("HEAD"), cancellable = true)
    private void accumulateWeights(SamplingContext context, SampleBuffer out, SamplingRegion v, CallbackInfo ci) {
        if (v.stepBlockX() != 1 || v.stepBlockY() != 1 || v.stepBlockZ() != 1 || boundingBox == null) return;
        ci.cancel();
        out.fill(0.0F);
        int x0 = Math.max(v.minBlockX(), boundingBox.getMinX()), x1 = Math.min(v.maxBlockX(), boundingBox.getMaxX());
        int y0 = Math.max(v.minBlockY(), boundingBox.getMinY()), y1 = Math.min(v.maxBlockY(), boundingBox.getMaxY());
        int z0 = Math.max(v.minBlockZ(), boundingBox.getMinZ()), z1 = Math.min(v.maxBlockZ(), boundingBox.getMaxZ());
        if (x0 > x1 || y0 > y1 || z0 > z1) return;

        for (int i = 0; i < pieces.size(); i++) {
            var piece = pieces.get(i);
            BlockBox box = piece.box();
            int ground = box.getMinY() + piece.groundLevelDelta();
            int low, high, margin = 11;
            switch (piece.terrainAdjustment()) {
                case NONE -> { continue; }
                case BURY -> { low = ground - 11; high = ground + 11; margin = 5; }
                case BEARD_THIN -> { low = ground - 12; high = ground + 11; }
                case BEARD_BOX -> { low = ground - 11; high = box.getMaxY() + 11; }
                case ENCAPSULATE -> { low = box.getMinY() - 11; high = box.getMaxY() + 11; }
                default -> throw new IllegalStateException("Unknown terrain adjustment");
            }
            low = Math.max(low, y0);
            high = Math.min(high, y1);
            if (low > high) continue;
            int maxX = Math.min(x1, box.getMaxX() + margin);
            int maxZ = Math.min(z1, box.getMaxZ() + margin);
            for (int x = Math.max(x0, box.getMinX() - margin); x <= maxX; x++) {
                int dx = Math.max(0, Math.max(box.getMinX() - x, x - box.getMaxX()));
                for (int z = Math.max(z0, box.getMinZ() - margin); z <= maxZ; z++) {
                    int dz = Math.max(0, Math.max(box.getMinZ() - z, z - box.getMaxZ()));
                    int index = v.getIndex(x - v.minBlockX(), low - v.minBlockY(), z - v.minBlockZ());
                    for (int y = low; y <= high; y++) {
                        int dy = y - ground;
                        float weight = switch (piece.terrainAdjustment()) {
                            case BURY -> getMagnitudeWeight(dx, dy / 2.0F, dz);
                            case BEARD_THIN -> c2me$thinWeight(dx, dy, dz) * 0.8F;
                            case BEARD_BOX -> getStructureWeight(dx, Math.max(0, Math.max(-dy, y - box.getMaxY())), dz, dy) * 0.8F;
                            case ENCAPSULATE -> getMagnitudeWeight(dx / 2.0F, Math.max(0, Math.max(box.getMinY() - y, y - box.getMaxY())) / 2.0F, dz / 2.0F) * 0.8F;
                            default -> 0.0F;
                        };
                        out.add(index++, weight);
                    }
                }
            }
        }
        for (int i = 0; i < junctions.size(); i++) {
            var junction = junctions.get(i);
            int cx = junction.getSourceX(), cy = junction.getSourceGroundY(), cz = junction.getSourceZ();
            int low = Math.max(y0, cy - 12), high = Math.min(y1, cy + 11);
            if (low > high) continue;
            for (int x = Math.max(x0, cx - 12); x <= Math.min(x1, cx + 11); x++) {
                for (int z = Math.max(z0, cz - 12); z <= Math.min(z1, cz + 11); z++) {
                    int index = v.getIndex(x - v.minBlockX(), low - v.minBlockY(), z - v.minBlockZ());
                    int kernel = ((z - cz + 12) * 24 + x - cx + 12) * 24 + low - cy + 12;
                    for (int y = low; y <= high; y++) {
                        out.add(index++, c2me$thinWeights[kernel++] * 0.4F);
                    }
                }
            }
        }
    }

    /**
     * @author ishland
     * @reason optimize impl
     */
    @Overwrite
    public float sample(final int blockX, final int blockY, final int blockZ) {
        float d = 0.0F;

        for (int i = 0; i < pieces.size(); i++) {
            StructureWeightSampler.Piece piece = pieces.get(i);
            BlockBox blockBox = piece.box();
            int m = Math.max(0, Math.max(blockBox.getMinX() - blockX, blockX - blockBox.getMaxX()));
            int n = Math.max(0, Math.max(blockBox.getMinZ() - blockZ, blockZ - blockBox.getMaxZ()));
            int o = blockBox.getMinY() + piece.groundLevelDelta();
            int p = blockY - o;

            d += switch (piece.terrainAdjustment()) { // 2 switch statement merged
                case NONE -> 0.0F;
                case BURY -> getMagnitudeWeight(m, p / 2.0F, n);
                case BEARD_THIN -> c2me$thinWeight(m, p, n) * 0.8F;
                case BEARD_BOX -> getStructureWeight(m, Math.max(0, Math.max(o - blockY, blockY - blockBox.getMaxY())), n, p) * 0.8F;
                case ENCAPSULATE -> getMagnitudeWeight(m / 2.0F, Math.max(0, Math.max(blockBox.getMinY() - blockY, blockY - blockBox.getMaxY())) / 2.0F, n / 2.0F) * 0.8F;
            };
        }

        for (int i = 0; i < junctions.size(); i++) {
            JigsawJunction jigsawJunction = junctions.get(i);
            int r = blockX - jigsawJunction.getSourceX();
            int l = blockY - jigsawJunction.getSourceGroundY();
            int m = blockZ - jigsawJunction.getSourceZ();
            d += c2me$thinWeight(r, l, m) * 0.4F;
        }

        return d;
    }

}
