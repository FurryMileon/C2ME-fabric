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
import net.minecraft.world.gen.densityfunction.DensityFunction;
import org.jetbrains.annotations.Nullable;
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

    @Shadow
    private static float getStructureWeight(int x, int y, int z, int yy) {
        throw new AbstractMethodError();
    }

    @Shadow @Final private @Nullable BlockBox boundingBox;

    @Shadow
    private static float getMagnitudeWeight(float dx, float dy, float dz) {
        throw new UnsupportedOperationException("Implemented via mixin");
    }

    @Unique private static float[] c2me$thinWeights;

    // Thin pieces and junctions use the same Y for the kernel and the vertical offset.
    // Build the table after vanilla has initialized its kernel, with the original rounding.
    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void cacheThinWeights(CallbackInfo ci) {
        float[] weights = new float[24 * 24 * 24];
        int index = 0;
        for (int z = -12; z < 12; z++) {
            for (int x = -12; x < 12; x++) {
                for (int y = -12; y < 12; y++) {
                    weights[index++] = getStructureWeight(x, y, z, y);
                }
            }
        }
        c2me$thinWeights = weights;
    }

    @Unique
    private static float c2me$thinWeight(int x, int y, int z) {
        if (x < -12 || x >= 12 || y < -12 || y >= 12 || z < -12 || z >= 12) return 0.0F;
        return c2me$thinWeights[((z + 12) * 24 + x + 12) * 24 + y + 12];
    }

    @Unique
    private StructureWeightSampler.Piece[] c2me$pieceArray;

    @Unique
    private JigsawJunction[] c2me$junctionArray;

    @Unique
    private void c2me$initArrays() {
        this.c2me$pieceArray = this.pieces.toArray(StructureWeightSampler.Piece[]::new);
        this.c2me$junctionArray = this.junctions.toArray(JigsawJunction[]::new);
    }

    /**
     * @author ishland
     * @reason optimize impl
     */
    @Overwrite
    public float sample(final int blockX, final int blockY, final int blockZ) {
        if (this.c2me$pieceArray == null || this.c2me$junctionArray == null) {
            this.c2me$initArrays();
        }

        float d = 0.0F;

        for (StructureWeightSampler.Piece piece : this.c2me$pieceArray) {
            BlockBox blockBox = piece.box();
            int m = Math.max(0, Math.max(blockBox.getMinX() - blockX, blockX - blockBox.getMaxX()));
            int n = Math.max(0, Math.max(blockBox.getMinZ() - blockZ, blockZ - blockBox.getMaxZ()));
            // The kernel ends at 11. Even the widest magnitude rule halves distance and stops at six.
            if (m >= 12 || n >= 12) continue;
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

        for (JigsawJunction jigsawJunction : this.c2me$junctionArray) {
            int r = blockX - jigsawJunction.getSourceX();
            int l = blockY - jigsawJunction.getSourceGroundY();
            int m = blockZ - jigsawJunction.getSourceZ();
            d += c2me$thinWeight(r, l, m) * 0.4F;
        }

        return d;
    }

}
