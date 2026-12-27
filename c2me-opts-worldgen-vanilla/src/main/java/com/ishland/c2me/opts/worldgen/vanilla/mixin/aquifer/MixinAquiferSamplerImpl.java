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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.aquifer;

import com.ishland.c2me.base.common.theinterface.INativeAquiferColumn;
import com.ishland.c2me.opts.worldgen.general.common.random_instances.RandomUtils;
import com.ishland.c2me.opts.worldgen.vanilla.common.aquifer.column.ColumnAir;
import com.ishland.c2me.opts.worldgen.vanilla.common.column.ColumnReuse;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.math.random.RandomSplitter;
import net.minecraft.world.dimension.DimensionType;
import net.minecraft.world.gen.chunk.AquiferSampler;
import net.minecraft.world.gen.chunk.VerticalBlockSample;
import net.minecraft.world.gen.sampler.Sampler;
import org.apache.commons.lang3.mutable.MutableDouble;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Arrays;
import java.util.BitSet;

@Mixin(AquiferSampler.Impl.class)
public abstract class MixinAquiferSamplerImpl implements ColumnReuse.Aquifer {

    @Shadow
    @Final
    private int startCellX;

    @Shadow
    @Final
    private int startCellY;

    @Shadow
    @Final
    private int startCellZ;

    @Shadow
    @Final
    private int cellCountZ;

    @Shadow @Final private int cellCountX;

    @Shadow @Final private long[] blockPositions;

    @Shadow @Final private RandomSplitter randomDeriver;

    @Shadow
    @Final
    private AquiferSampler.FluidLevel[] waterLevels;

    @Shadow
    @Final
    private static int[][] CHUNK_POS_OFFSETS;

    @Shadow
    @Final
    private Sampler.Contextual barrierNoise;

    @Shadow
    @Final
    private Sampler.Contextual fluidLevelFloodednessNoise;

    @Shadow
    @Final
    private Sampler.Contextual fluidTypeNoise;

    @Shadow
    @Final
    private static double FLUID_TICK_DENSITY_FACTOR_THRESHOLD;

    @Shadow
    private boolean needsFluidTick;

    @Shadow
    @Final
    private AquiferSampler.FluidLevelSampler fluidLevelSampler;

    @Shadow protected abstract int index(int x, int y, int z);

    @Shadow
    protected static double densityFactor(int i, int a) {
        throw new AbstractMethodError();
    }

    @Shadow protected abstract int getNoiseBasedFluidLevel(int blockX, int blockY, int blockZ, int surfaceHeightEstimate);

    @Shadow protected abstract AquiferSampler.FluidLevel getWaterLevel(int i);

    @Shadow @Final private int maxY;
    @Shadow
    @Final
    private Sampler.Contextual exclusion;

    @Shadow
    protected abstract int adjustEstimatedHighestSurfaceLevel(int estimatedHighestSurfaceLevel);

    @Unique
    private int c2me$packed1;
    @Unique
    private int c2me$packed2;
    @Unique
    private int c2me$packed3;
    @Unique
    private int c2me$packed4;

    @Unique
    private double c2me$mutableDoubleThingy;

    @Unique
    private short[] c2me$packedBlockPositions;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void onInit(CallbackInfo info) {
        // preload position cache
        if (this.blockPositions.length % (this.cellCountX * this.cellCountZ) != 0) {
            throw new AssertionError("Array length");
        }

        int sizeY = this.blockPositions.length / (this.cellCountX * this.cellCountZ);

        this.c2me$packedBlockPositions = new short[this.blockPositions.length];

        final Random random = RandomUtils.getRandom(this.randomDeriver);
        // index: y, z, x
        for (int y = 0; y < sizeY; y++) {
            for (int z = 0; z < this.cellCountZ; z++) {
                for (int x = 0; x < this.cellCountX; x++) {
                    final int x1 = x + this.startCellX;
                    final int y1 = y + this.startCellY;
                    final int z1 = z + this.startCellZ;
                    RandomUtils.derive(this.randomDeriver, random, x1, y1, z1);
                    int r0 = random.nextInt(10);
                    int r1 = random.nextInt(9);
                    int r2 = random.nextInt(10);
                    int x2 = x1 * 16 + r0;
                    int y2 = y1 * 12 + r1;
                    int z2 = z1 * 16 + r2;
                    int index = this.index(x1, y1, z1);
                    this.blockPositions[index] = BlockPos.asLong(x2, y2, z2);
                    this.c2me$packedBlockPositions[index] = (short) ((r0 << 8) | (r1 << 4) | r2);
                    if (BlockPos.unpackLongY(this.blockPositions[index]) != y2) {
                        this.c2me$packedBlockPositions[index] |= (short) c2me$FAR;
                        this.c2me$wrapped = true;
                    }
                }
            }
        }
        for (long blockPosition : this.blockPositions) {
            if (blockPosition == Long.MAX_VALUE) {
                throw new AssertionError("Array initialization");
            }
        }
        // The height search, the prepared columns and carving share the
        // same boxes. A one-column structure query cannot amortise them.
        if (this.cellCountX == 3 && this.cellCountZ == 3 && ColumnReuse.GROUP_LEVELS
                && (Object) this instanceof ColumnAir air && air.c2me$canGroupLevels()) {
            this.c2me$boxLimits = new int[this.waterLevels.length];
        }
    }

    @Unique
    private static int c2me$unpackPackedX(int packed) {
        return packed >> 8;
    }

    @Unique
    private static int c2me$unpackPackedY(int packed) {
        return (packed >> 4) & 0b1111;
    }

    @Unique
    private static int c2me$unpackPackedZ(int packed) {
        return packed & 0b1111;
    }

    @Unique
    private static int c2me$unpackPackedDist(int packed) {
        return packed >> 20;
    }

    private static int c2me$unpackPackedPosIdx(int packed) {
        return packed & 0xffff;
    }

    /**
     * @author ishland
     * @reason make C2 happier by splitting method into many
     */
    @Overwrite
    public BlockState apply(final int blockX, final int blockY, final int blockZ, double density) {
        if (density > 0.0) {
            this.needsFluidTick = false;
            return null;
        }
        // Other mods redirect this call inside apply. The column shortcut
        // steps back for them, but their injector runs before that guard.
        AquiferSampler.FluidLevel fluidLevel = this.fluidLevelSampler.getFluidLevel(blockX, blockY, blockZ);
        if (this.c2me$usesBox(blockY)) return this.c2me$sampleBox(blockX, blockY, blockZ, density, true);
        return this.c2me$sampleWithLevel(blockX, blockY, blockZ, density, fluidLevel);
    }

    // One entry per possible lower corner of a 2x3x2 candidate box.
    // Zero: unknown. MIN_VALUE: all twelve levels agree. Otherwise an air bound.
    @Unique private int[] c2me$boxLimits;
    @Unique private long[] c2me$openings;

    @Override
    public void c2me$fillColumn(int x, int z, int bottom, int top, float[] densities, int offset,
                                BlockState[] states, BitSet fluidUpdates) {
        if (this.c2me$boxLimits != null && top >= 63 && (Object) this instanceof INativeAquiferColumn kernel) {
            if (this.c2me$openings == null) this.c2me$openings = new long[(states.length + 63) >>> 6];
            if (kernel.c2me$openings(densities, offset, top + 1, this.c2me$openings)) {
                Arrays.fill(states, 0, top + 1, VerticalBlockSample.GROUND);
                for (int word = 0; word <= top >>> 6; word++) {
                    for (long bits = this.c2me$openings[word]; bits != 0; bits &= bits - 1) {
                        int i = (word << 6) + Long.numberOfTrailingZeros(bits);
                        this.c2me$fillOpening(x, z, bottom, top, i, densities[offset + i], states, fluidUpdates);
                    }
                }
                if (densities[offset + top] > 0.0f) this.needsFluidTick = false;
                return;
            }
        }
        // The last probe's flag is observable even when the column needs no update.
        for (int i = 0; i <= top; i++) {
            float density = densities[offset + i];
            if (density > 0.0f) {
                states[i] = VerticalBlockSample.GROUND;
                this.needsFluidTick = false;
            } else {
                this.c2me$fillOpening(x, z, bottom, top, i, density, states, fluidUpdates);
            }
        }
    }

    @Unique
    private void c2me$fillOpening(int x, int z, int bottom, int top, int i, float density,
                                  BlockState[] states, BitSet fluidUpdates) {
        int y = bottom + i;
        BlockState state = this.c2me$usesBox(y) ? this.c2me$sampleBox(x, y, z, density, i == top)
                : this.c2me$sampleWithLevel(x, y, z, density, this.fluidLevelSampler.getFluidLevel(x, y, z));
        states[i] = state;
        if (state != VerticalBlockSample.AIR && state != VerticalBlockSample.GROUND && this.needsFluidTick) {
            fluidUpdates.set(i);
        }
    }

    @Unique
    private boolean c2me$usesBox(int y) {
        // The bottom boundary has a special water-over-lava tick. The top
        // cutoff uses the global picker instead of any of the twelve levels.
        return this.c2me$boxLimits != null && y > -54 && y <= this.maxY;
    }

    @Unique
    private BlockState c2me$sampleBox(int x, int y, int z, double density, boolean needFlag) {
        int base = this.index((x - 5) >> 4, Math.floorDiv(y + 1, 12) - 1, (z - 5) >> 4);
        int limit = this.c2me$boxLimits[base];
        if (limit == 0) limit = this.c2me$boxLimits[base] = this.c2me$boxLimit(base);
        if (limit == Integer.MIN_VALUE) {
            // Same status: every pair has zero pressure and no level change.
            this.needsFluidTick = false;
            return this.waterLevels[base].getBlockState(y);
        }
        // An interior dry result doesn't set a bit in the column's fluid
        // mask. A public call or final probe must always set the flag.
        if (!needFlag && y >= limit) return VerticalBlockSample.AIR;
        return this.c2me$sampleMixedBox(x, y, z, density);
    }

    @Unique
    private BlockState c2me$sampleMixedBox(int x, int y, int z, double density) {
        // Above the lava cutoff the generator picks water or air, and all
        // twelve levels are in the cache. Rank only the mixed boxes.
        this.aquiferExtracted$refreshDistPosIdx(x, y, z);
        var levels = this.waterLevels;
        var first = levels[c2me$unpackPackedPosIdx(this.c2me$packed1)];
        int d1 = c2me$unpackPackedDist(this.c2me$packed1);
        int d2 = c2me$unpackPackedDist(this.c2me$packed2);
        // similarity = 1 - gap/25. A positive value needs gap < 25;
        // the inclusive flow threshold is the gap 12² - 10² = 44.
        if (d2 - d1 >= 25) {
            this.needsFluidTick = d2 - d1 <= 44 && !first.equals(levels[c2me$unpackPackedPosIdx(this.c2me$packed2)]);
            return first.getBlockState(y);
        }

        var second = levels[c2me$unpackPackedPosIdx(this.c2me$packed2)];
        var third = levels[c2me$unpackPackedPosIdx(this.c2me$packed3)];
        int d3 = c2me$unpackPackedDist(this.c2me$packed3);
        if (first.y != second.y || first.state != second.state
                || (d3 - d2 < 25 && (second.y != third.y || second.state != third.state))) {
            return this.aquiferExtracted$applyPost(density, x, y, z);
        }

        // First and second agree, and the third agrees or is too far
        // from either to contribute pressure. A 1-3 tick implies a 2-3
        // tick; a 1-4 gap within the limit also bounds the 1-3 gap.
        this.needsFluidTick = (d3 - d2 <= 44 && !second.equals(third))
                || (c2me$unpackPackedDist(this.c2me$packed4) - d1 <= 44
                && !first.equals(levels[c2me$unpackPackedPosIdx(this.c2me$packed4)]));
        return first.getBlockState(y);
    }

    @Unique
    private int c2me$boxLimit(int base) {
        AquiferSampler.FluidLevel first = this.getWaterLevel(base);
        int low = first.y, high = first.y;
        boolean sameState = true;
        int width = this.cellCountX, stride = width * this.cellCountZ;
        for (int dy = 0; dy < 3; dy++) {
            for (int dz = 0; dz < 2; dz++) {
                int row = base + dy * stride + dz * width;
                for (int index = row; index <= row + 1; index++) {
                    AquiferSampler.FluidLevel level = this.getWaterLevel(index);
                    low = Math.min(low, level.y);
                    high = Math.max(high, level.y);
                    sameState &= first.state == level.state;
                }
            }
        }
        if (sameState && low == high) return Integer.MIN_VALUE;
        // As in ColumnAir.limit, y >= high + 5 implies q <= -2.2 for
        // unequal levels. Preserve the scalar path for overflowing sums.
        if (low < -0x1000000 || high > 0x1000000) return Integer.MAX_VALUE;
        return high == -5 ? 1 : high + 5;
    }

    @Unique
    private BlockState c2me$sampleWithLevel(int blockX, int blockY, int blockZ, double density,
                                            AquiferSampler.FluidLevel fluidLevel) {
        if (blockY > this.maxY) {
            this.needsFluidTick = false;
            return fluidLevel.getBlockState(blockY);
        }
        if (fluidLevel.getBlockState(blockY).is(Blocks.LAVA)) {
            this.needsFluidTick = false;
            return Blocks.LAVA.getDefaultState();
        }
        aquiferExtracted$refreshDistPosIdx(blockX, blockY, blockZ);
        return aquiferExtracted$applyPost(density, blockX, blockY, blockZ);
    }

    @Unique
    private @Nullable BlockState aquiferExtracted$applyPost(double density, int blockX, int blockY, int blockZ) {
        AquiferSampler.FluidLevel fluidLevel2 = this.c2me$getWaterLevelIndexed(c2me$unpackPackedPosIdx(this.c2me$packed1));
        double d = densityFactor(c2me$unpackPackedDist(this.c2me$packed1), c2me$unpackPackedDist(this.c2me$packed2));
        BlockState blockState = fluidLevel2.getBlockState(blockY);
        if (d <= 0.0) {
            if (d >= FLUID_TICK_DENSITY_FACTOR_THRESHOLD) {
                AquiferSampler.FluidLevel fluidLevel3 = this.c2me$getWaterLevelIndexed(c2me$unpackPackedPosIdx(this.c2me$packed2));
                this.needsFluidTick = !fluidLevel2.equals(fluidLevel3);
            } else {
                this.needsFluidTick = false;
            }
            return blockState;
        } else if (blockState.is(Blocks.WATER) && this.fluidLevelSampler.getFluidLevel(blockX, blockY - 1, blockZ).getBlockState(blockY - 1).is(Blocks.LAVA)) {
            this.needsFluidTick = true;
            return blockState;
        } else {
//            MutableDouble mutableDouble = new MutableDouble(Double.NaN); // 234MB/s alloc rate at 480 cps
            this.c2me$mutableDoubleThingy = Double.NaN;
            AquiferSampler.FluidLevel fluidLevel3 = this.c2me$getWaterLevelIndexed(c2me$unpackPackedPosIdx(this.c2me$packed2));
            double e = d * this.c2me$calculateDensityModified(blockX, blockY, blockZ, fluidLevel2, fluidLevel3);
            if (density + e > 0.0) {
                this.needsFluidTick = false;
                return null;
            } else {
                return aquiferExtracted$getFinalBlockState(blockX, blockY, blockZ, density, d, fluidLevel2, fluidLevel3, blockState);
            }
        }
    }

    @Unique
    private BlockState aquiferExtracted$getFinalBlockState(int blockX, int blockY, int blockZ, double density, double d, AquiferSampler.FluidLevel fluidLevel2, AquiferSampler.FluidLevel fluidLevel3, BlockState blockState) {
        AquiferSampler.FluidLevel fluidLevel4 = this.c2me$getWaterLevelIndexed(c2me$unpackPackedPosIdx(this.c2me$packed3));
        int dist1 = c2me$unpackPackedDist(this.c2me$packed1);
        int dist2 = c2me$unpackPackedDist(this.c2me$packed2);
        int dist3 = c2me$unpackPackedDist(this.c2me$packed3);
        int dist4 = c2me$unpackPackedDist(this.c2me$packed4);
        double f = densityFactor(dist1, dist3);
        if (aquiferExtracted$extractedCheckFG(blockX, blockY, blockZ, density, d, fluidLevel2, f, fluidLevel4)) return null;

        double h = densityFactor(dist2, dist3);
        if (aquiferExtracted$extractedCheckFG(blockX, blockY, blockZ, density, d, fluidLevel3, h, fluidLevel4)) return null;

//        this.needsFluidTick = true;
        boolean bl = !fluidLevel2.equals(fluidLevel3);
        boolean bl2 = h >= FLUID_TICK_DENSITY_FACTOR_THRESHOLD && !fluidLevel3.equals(fluidLevel4);
        boolean bl3 = f >= FLUID_TICK_DENSITY_FACTOR_THRESHOLD && !fluidLevel2.equals(fluidLevel4);
        if (!bl && !bl2 && !bl3) {
            this.needsFluidTick = f >= FLUID_TICK_DENSITY_FACTOR_THRESHOLD
                    && densityFactor(dist1, dist4) >= FLUID_TICK_DENSITY_FACTOR_THRESHOLD
                    && !fluidLevel2.equals(this.c2me$getWaterLevelIndexed(c2me$unpackPackedPosIdx(this.c2me$packed4)));
        } else {
            this.needsFluidTick = true;
        }
        return blockState;
    }

    @Unique
    private boolean aquiferExtracted$extractedCheckFG(int blockX, int blockY, int blockZ, double density, double d, AquiferSampler.FluidLevel fluidLevel2, double f, AquiferSampler.FluidLevel fluidLevel4) {
        if (f > 0.0) {
            double g = d * f * this.c2me$calculateDensityModified(blockX, blockY, blockZ, fluidLevel2, fluidLevel4);
            if (density + g > 0.0) {
                this.needsFluidTick = false;
                return true;
            }
        }
        return false;
    }

    @Unique
    private static int c2me$packCell(int dxBase, int dyBase, int dzBase, int packedPos, int seq, int posIdx) {
        // Vanilla ranks the Y it unpacks, thousands of blocks away: never among the nearest, at least eight
        // of the twelve candidates being closer.
        if ((packedPos & c2me$FAR) != 0) return (2047 << 20) | (seq << 16) | posIdx;
        int dx = dxBase + c2me$unpackPackedX(packedPos);
        int dy = dyBase + c2me$unpackPackedY(packedPos);
        int dz = dzBase + c2me$unpackPackedZ(packedPos);
        return ((dx * dx + dy * dy + dz * dz) << 20) | (seq << 16) | posIdx;
    }

    // Marks a packed candidate whose Y is outside the twelve bits of a block position.
    @Unique private static final int c2me$FAR = 0x8000;
    @Unique private boolean c2me$wrapped;
    @Unique private int c2me$rankX;
    @Unique private int c2me$rankZ;
    @Unique private int c2me$rankGy = Integer.MIN_VALUE;
    @Unique private int[] c2me$ranks;

    @Unique
    private void aquiferExtracted$refreshDistPosIdx(int x, int y, int z) {
        int gy = Math.floorDiv(y + 1, 12);
        // Terrain generation visits a column in descending y. Reuse only the geometric
        // ranks for this group of 12 heights. Fluid sampling stays lazy and in order.
        if (!this.c2me$wrapped && (Object) this instanceof INativeAquiferColumn kernel) {
            if (this.c2me$rankGy != gy || this.c2me$rankX != x || this.c2me$rankZ != z) {
                int gx = (x - 5) >> 4;
                int gz = (z - 5) >> 4;
                if (this.c2me$ranks == null) this.c2me$ranks = new int[64];
                if (kernel.c2me$rankColumn(this.c2me$packedBlockPositions, this.c2me$ranks,
                        this.index(gx, gy - 1, gz), this.cellCountX, this.cellCountX * this.cellCountZ,
                        (gx << 4) - x, (gz << 4) - z)) {
                    this.c2me$rankX = x;
                    this.c2me$rankZ = z;
                    this.c2me$rankGy = gy;
                } else {
                    this.c2me$rankGy = Integer.MIN_VALUE;
                }
            }
            if (this.c2me$rankGy == gy) {
                int lane = y + 1 - gy * 12;
                this.c2me$packed1 = this.c2me$ranks[lane];
                this.c2me$packed2 = this.c2me$ranks[16 + lane];
                this.c2me$packed3 = this.c2me$ranks[32 + lane];
                this.c2me$packed4 = this.c2me$ranks[48 + lane];
                return;
            }
        }
        this.c2me$rankScalar(x, y, z, gy);
    }

    @Unique
    private void c2me$rankScalar(int x, int y, int z, int gy) {
        int gx = (x - 5) >> 4;
        int gz = (z - 5) >> 4;
        int bx0 = (gx << 4) - x;
        int bx1 = ((gx + 1) << 4) - x;
        int bz0 = (gz << 4) - z;
        int bz1 = ((gz + 1) << 4) - z;
        int t;

        int idx = this.index(gx, gy - 1, gz);
        int idxStride = this.cellCountZ * this.cellCountX;
        int dyb = (gy - 1) * 12 - y;
        int a0 = c2me$packCell(bx0, dyb, bz0, this.c2me$packedBlockPositions[idx], 11, idx);
        int a1 = c2me$packCell(bx1, dyb, bz0, this.c2me$packedBlockPositions[idx + 1], 5, idx + 1);
        int a2 = c2me$packCell(bx0, dyb, bz1, this.c2me$packedBlockPositions[idx + cellCountX], 10, idx + cellCountX);
        int a3 = c2me$packCell(bx1, dyb, bz1, this.c2me$packedBlockPositions[idx + cellCountX + 1], 4, idx + cellCountX + 1);
        t = Math.min(a0, a1); a1 = Math.max(a0, a1); a0 = t;
        t = Math.min(a2, a3); a3 = Math.max(a2, a3); a2 = t;
        t = Math.min(a0, a2); a2 = Math.max(a0, a2); a0 = t;
        t = Math.min(a1, a3); a3 = Math.max(a1, a3); a1 = t;
        t = Math.min(a1, a2); a2 = Math.max(a1, a2); a1 = t;

        idx += idxStride;
        dyb += 12;
        int b0 = c2me$packCell(bx0, dyb, bz0, this.c2me$packedBlockPositions[idx], 9, idx);
        int b1 = c2me$packCell(bx1, dyb, bz0, this.c2me$packedBlockPositions[idx + 1], 3, idx + 1);
        int b2 = c2me$packCell(bx0, dyb, bz1, this.c2me$packedBlockPositions[idx + cellCountX], 8, idx + cellCountX);
        int b3 = c2me$packCell(bx1, dyb, bz1, this.c2me$packedBlockPositions[idx + cellCountX + 1], 2, idx + cellCountX + 1);
        t = Math.min(b0, b1); b1 = Math.max(b0, b1); b0 = t;
        t = Math.min(b2, b3); b3 = Math.max(b2, b3); b2 = t;
        t = Math.min(b0, b2); b2 = Math.max(b0, b2); b0 = t;
        t = Math.min(b1, b3); b3 = Math.max(b1, b3); b1 = t;
        t = Math.min(b1, b2); b2 = Math.max(b1, b2); b1 = t;

        idx += idxStride;
        dyb += 12;
        int c0 = c2me$packCell(bx0, dyb, bz0, this.c2me$packedBlockPositions[idx], 7, idx);
        int c1 = c2me$packCell(bx1, dyb, bz0, this.c2me$packedBlockPositions[idx + 1], 1, idx + 1);
        int c2 = c2me$packCell(bx0, dyb, bz1, this.c2me$packedBlockPositions[idx + cellCountX], 6, idx + cellCountX);
        int c3 = c2me$packCell(bx1, dyb, bz1, this.c2me$packedBlockPositions[idx + cellCountX + 1], 0, idx + cellCountX + 1);
        t = Math.min(c0, c1); c1 = Math.max(c0, c1); c0 = t;
        t = Math.min(c2, c3); c3 = Math.max(c2, c3); c2 = t;
        t = Math.min(c0, c2); c2 = Math.max(c0, c2); c0 = t;
        t = Math.min(c1, c3); c3 = Math.max(c1, c3); c1 = t;
        t = Math.min(c1, c2); c2 = Math.max(c1, c2); c1 = t;

        int m0 = Math.min(a0, b3);
        int m1 = Math.min(a1, b2);
        int m2 = Math.min(a2, b1);
        int m3 = Math.min(a3, b0);
        t = Math.min(m0, m2); m2 = Math.max(m0, m2); m0 = t;
        t = Math.min(m1, m3); m3 = Math.max(m1, m3); m1 = t;
        t = Math.min(m0, m1); m1 = Math.max(m0, m1); m0 = t;
        t = Math.min(m2, m3); m3 = Math.max(m2, m3); m2 = t;

        int r0 = Math.min(m0, c3);
        int r1 = Math.min(m1, c2);
        int r2 = Math.min(m2, c1);
        int r3 = Math.min(m3, c0);
        t = Math.min(r0, r2); r2 = Math.max(r0, r2); r0 = t;
        t = Math.min(r1, r3); r3 = Math.max(r1, r3); r1 = t;
        t = Math.min(r0, r1); r1 = Math.max(r0, r1); r0 = t;
        t = Math.min(r2, r3); r3 = Math.max(r2, r3); r2 = t;

//        this.c2me$dist1 = A >> 20;
//        this.c2me$dist2 = B >> 20;
//        this.c2me$dist3 = C >> 20;
//        this.c2me$pos1 = this.blockPositions[A & 0xffff];
//        this.c2me$pos2 = this.blockPositions[B & 0xffff];
//        this.c2me$pos3 = this.blockPositions[C & 0xffff];
        this.c2me$packed1 = r0;
        this.c2me$packed2 = r1;
        this.c2me$packed3 = r2;
        this.c2me$packed4 = r3;
    }

    @Unique
    private AquiferSampler.FluidLevel c2me$getWaterLevelIndexed(int index) {
        return this.getWaterLevel(index);
    }

    /**
     * @author ishland
     * @reason optimize
     */
    @Overwrite
    private int getFluidBlockY(int blockX, int blockY, int blockZ, AquiferSampler.FluidLevel defaultFluidLevel, int surfaceHeightEstimate, boolean bl) {
        // Exclusion can only dry a center, and floodedness is much the cheaper of the two to sample. Sampling it
        // first is only safe when neither depends on anything but the position.
        boolean floodednessFirst = (Object) this instanceof ColumnAir.Positional positional && positional.c2me$positionOnly();
        boolean excluded = !floodednessFirst && this.exclusion.sample(blockX, blockY, blockZ) > (double)0.0F;
        double d = -1.0;
        double e = -1.0;
        if (!excluded) {
            int i = this.adjustEstimatedHighestSurfaceLevel(surfaceHeightEstimate) - blockY;
            double f = bl ? MathHelper.clampedLerp((double) i / 64.0, 1.0, 0.0) : 0.0; // inline
            double g = Math.clamp(this.fluidLevelFloodednessNoise.sample(blockX, blockY, blockZ), -1.0, 1.0);
            double delta = (f - 1.0) / (0.0 - 1.0);
            d = g - (-0.8 + delta * (0.4 - (-0.8))); // inline
            e = g - (-0.3 + delta * (0.8 - (-0.3))); // inline
            if (floodednessFirst && (d > 0.0 || e > 0.0) && this.exclusion.sample(blockX, blockY, blockZ) > (double)0.0F) {
                d = -1.0;
                e = -1.0;
            }
        }

        int i;
        if (e > 0.0) {
            i = defaultFluidLevel.y;
        } else if (d > 0.0) {
            i = this.getNoiseBasedFluidLevel(blockX, blockY, blockZ, surfaceHeightEstimate);
        } else {
            i = DimensionType.BELOW_MIN_HEIGHT;
        }

        return i;
    }

    /**
     * @author ishland
     * @reason optimize, split method into many
     */
    @Overwrite
    private double calculateDensity(
            int blockX, int blockY, int blockZ, MutableDouble mutableDouble, AquiferSampler.FluidLevel fluidLevel, AquiferSampler.FluidLevel fluidLevel2
    ) {
        BlockState blockState = fluidLevel.getBlockState(blockY);
        BlockState blockState2 = fluidLevel2.getBlockState(blockY);
        if ((!blockState.is(Blocks.LAVA) || !blockState2.is(Blocks.WATER)) && (!blockState.is(Blocks.WATER) || !blockState2.is(Blocks.LAVA))) {
            int j = Math.abs(fluidLevel.y - fluidLevel2.y);
            if (j == 0) {
                return 0.0;
            } else {
                double d = 0.5 * (double)(fluidLevel.y + fluidLevel2.y);
                final double q = aquiferExtracted$getQ(blockY, d, j);

                return aquiferExtracted$postCalculateDensity(blockX, blockY, blockZ, mutableDouble, q);
            }
        } else {
            return 2.0;
        }
    }

    private double c2me$calculateDensityModified(
            int blockX, int blockY, int blockZ, AquiferSampler.FluidLevel fluidLevel, AquiferSampler.FluidLevel fluidLevel2
    ) {
        BlockState blockState = fluidLevel.getBlockState(blockY);
        BlockState blockState2 = fluidLevel2.getBlockState(blockY);
        if ((!blockState.is(Blocks.LAVA) || !blockState2.is(Blocks.WATER)) && (!blockState.is(Blocks.WATER) || !blockState2.is(Blocks.LAVA))) {
            int j = Math.abs(fluidLevel.y - fluidLevel2.y);
            if (j == 0) {
                return 0.0;
            } else {
                double d = 0.5 * (double)(fluidLevel.y + fluidLevel2.y);
                final double q = aquiferExtracted$getQ(blockY, d, j);

                return aquiferExtracted$postCalculateDensityModified(blockX, blockY, blockZ, q);
            }
        } else {
            return 2.0;
        }
    }

    @Unique
    private double aquiferExtracted$postCalculateDensity(int blockX, int blockY, int blockZ, MutableDouble mutableDouble, double q) {
        double r;
        if (!(q < -2.0) && !(q > 2.0)) {
            double s = mutableDouble.doubleValue();
            if (Double.isNaN(s)) {
                double t = this.barrierNoise.sample(blockX, blockY, blockZ);
                mutableDouble.setValue(t);
                r = t;
            } else {
                r = s;
            }
        } else {
            r = 0.0;
        }

        return 2.0 * (r + q);
    }

    @Unique
    private double aquiferExtracted$postCalculateDensityModified(int blockX, int blockY, int blockZ, double q) {
        double r;
        if (!(q < -2.0) && !(q > 2.0)) {
            double s = this.c2me$mutableDoubleThingy;
            if (Double.isNaN(s)) {
                double t = this.barrierNoise.sample(blockX, blockY, blockZ);
                this.c2me$mutableDoubleThingy = t;
                r = t;
            } else {
                r = s;
            }
        } else {
            r = 0.0;
        }

        return 2.0 * (r + q);
    }

    @Unique
    private static double aquiferExtracted$getQ(double i, double d, double j) {
        double e = i + 0.5 - d;
        double f = j / 2.0;
        double o = f - Math.abs(e);
        double q;
        if (e > 0.0) {
            if (o > 0.0) {
                q = o / 1.5;
            } else {
                q = o / 2.5;
            }
        } else {
            double p = 3.0 + o;
            if (p > 0.0) {
                q = p / 3.0;
            } else {
                q = p / 10.0;
            }
        }
        return q;
    }

    /**
     * @author ishland
     * @reason optimize
     */
    @Overwrite
    private BlockState getFluidBlockState(int blockX, int blockY, int blockZ, AquiferSampler.FluidLevel defaultFluidLevel, int fluidLevel) {
        BlockState blockState = defaultFluidLevel.state;
        if (fluidLevel <= -10 && fluidLevel != DimensionType.BELOW_MIN_HEIGHT && defaultFluidLevel.state != Blocks.LAVA.getDefaultState()) {
            int k = blockX >> 6; // floorDiv(blockX, 64)
            int l = Math.floorDiv(blockY, 40);
            int m = blockZ >> 6; // floorDiv(blockZ, 64)
            double d = this.fluidTypeNoise.sample(k, l, m);
            if (Math.abs(d) > 0.3) {
                blockState = Blocks.LAVA.getDefaultState();
            }
        }

        return blockState;
    }

}
