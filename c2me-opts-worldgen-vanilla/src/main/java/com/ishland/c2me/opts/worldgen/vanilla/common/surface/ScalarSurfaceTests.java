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

package com.ishland.c2me.opts.worldgen.vanilla.common.surface;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.base.mixin.access.IXoroshiro128PlusPlusRandomDeriver;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.random.RandomSplitter;
import net.minecraft.util.math.random.Xoroshiro128PlusPlusRandom;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.gen.surfacebuilder.BooleanSupplier;
import net.minecraft.world.gen.surfacebuilder.MaterialRuleContext;

import java.util.function.DoubleSupplier;

public final class ScalarSurfaceTests {
    private ScalarSurfaceTests() {
    }

    /** The direct holder set is fixed. Adjacent depths, and often the next column too,
     * have the same registry entry even though the material context's Y stamp changes. */
    public static final class DirectBiome implements BooleanSupplier {
        public static final boolean SUPPORTED = WorldgenMixins.unmodified(RegistryEntryList.Direct.class, "contains")
                && WorldgenMixins.unmodified(RegistryEntry.Reference.class)
                && WorldgenMixins.unmodified(MaterialRuleContext.class, "getCurrentBiome");

        final MaterialRuleContext context;
        private final RegistryEntryList.Direct<Biome> biomes;
        private RegistryEntry<Biome> accepted;
        private RegistryEntry<Biome> rejected;

        public DirectBiome(MaterialRuleContext context, RegistryEntryList.Direct<Biome> biomes) {
            this.context = context;
            this.biomes = biomes;
        }

        @Override public boolean get() {
            return contains(context.getCurrentBiome());
        }

        boolean contains(RegistryEntry<Biome> biome) {
            if (biome == accepted && biome != null) return true;
            if (biome == rejected && biome != null) return false;
            return check(biome);
        }

        private boolean check(RegistryEntry<Biome> biome) {
            boolean result = biomes.contains(biome);
            if (biome.getClass() == RegistryEntry.Reference.class) {
                if (result) accepted = biome;
                else rejected = biome;
            }
            return result;
        }
    }

    // Stone depth changes with the position, everything in the limit only with the column.
    // Nothing is called back during a test, so it needs no stamp, boxing or cached result.
    public record StoneDepth(MaterialRuleContext context, int offset, boolean addSurfaceDepth, int secondaryDepthRange,
                             boolean ceiling) implements BooleanSupplier {
        public int limit() {
            return 1 + offset + (addSurfaceDepth ? context.getRunDepth() : 0) + (secondaryDepthRange == 0 ? 0
                    : (int) MathHelper.map(context.getSecondaryDepth(), -1.0, 1.0, 0.0, secondaryDepthRange));
        }

        @Override public boolean get() {
            return (ceiling ? context.getStoneDepthBelow() : context.getStoneDepthAbove()) <= limit();
        }
    }

    /** Below the preliminary surface of a column this is false at every height. */
    public record AboveSurface(MaterialRuleContext context) implements BooleanSupplier {
        @Override public boolean get() {
            return context.getBlockY() >= context.estimateSurfaceHeight();
        }
    }

    // Outside the transition band no positional RNG is used and there is no
    // reason to update a LazyYCondition's stamp or its boxed cached result.
    public record VerticalBand(MaterialRuleContext context, int floor, int ceiling, BooleanSupplier transition)
            implements BooleanSupplier {
        @Override public boolean get() {
            return at(context.getBlockY());
        }

        boolean at(int y) {
            if (y <= floor) return true;
            if (y >= ceiling) return false;
            return transition instanceof GradientMask mask ? mask.at(y) : transition.get();
        }

        // An unspecialized transition can call arbitrary code, so it is never
        // entered by a span query. The floor test has priority over the ceiling.
        int uniformBottom(int y) {
            if (y <= floor) return Integer.MIN_VALUE;
            if (y >= ceiling) return Math.max(floor + 1, ceiling);
            return transition instanceof GradientMask mask ? mask.uniformBottom(y) : y + 1;
        }

        public static VerticalBand create(MaterialRuleContext context, int floor, int ceiling,
                                          RandomSplitter splitter, BooleanSupplier original) {
            if (GradientMask.PLAIN && ceiling > floor + 1L && ceiling <= floor + 32L
                    && splitter.getClass() == Xoroshiro128PlusPlusRandom.Splitter.class
                    && ((IXoroshiro128PlusPlusRandomDeriver) splitter).getSeedHi() != 0L) {
                original = new GradientMask(context, floor, ceiling, (IXoroshiro128PlusPlusRandomDeriver) splitter);
            }
            return new VerticalBand(context, floor, ceiling, original);
        }
    }

    /** A short vertical gradient is one bit per height. Bit zero is the solid floor. */
    private static final class GradientMask implements BooleanSupplier {
        private static final boolean PLAIN = RunDepthPlane.PLAIN_RANDOM
                && WorldgenMixins.unmodified(MathHelper.class, "hashCode", "map", "getLerpProgress", "lerp")
                && WorldgenMixins.unmodified(MaterialRuleContext.class, "getBlockX", "getBlockY", "getBlockZ");
        private final MaterialRuleContext context;
        private final int floor;
        private final int[] thresholds;
        private final long lo, hi;
        private int x, z, bits;

        GradientMask(MaterialRuleContext context, int floor, int ceiling, IXoroshiro128PlusPlusRandomDeriver splitter) {
            this.context = context;
            this.floor = floor;
            this.lo = splitter.getSeedLo();
            this.hi = splitter.getSeedHi();
            this.thresholds = new int[ceiling - floor - 1];
            for (int i = 0; i < thresholds.length; i++) {
                // nextFloat() has exactly 24 bits. For an integer draw the
                // strict comparison against p * 2^24 is unchanged by ceil.
                double p = MathHelper.map(floor + 1 + i, floor, ceiling, 1.0, 0.0);
                thresholds[i] = (int) Math.ceil(p * 0x1p24);
            }
        }

        private int column() {
            int x = context.getBlockX(), z = context.getBlockZ();
            if (bits != 0 && x == this.x && z == this.z) return bits;
            int mask = 1;
            for (int i = 0; i < thresholds.length; i++) {
                long low = MathHelper.hashCode(x, floor + 1 + i, z) ^ lo;
                // Only the first draw of the positional generator is used.
                // Nonzero hi excludes the constructor's (0,0) seed substitution.
                int draw = (int) ((Long.rotateLeft(low + hi, 17) + low) >>> 40);
                mask |= ((draw - thresholds[i]) >>> 31) << (i + 1);
            }
            this.x = x;
            this.z = z;
            return bits = mask;
        }

        @Override public boolean get() {
            return at(context.getBlockY());
        }

        boolean at(int y) {
            return (column() & 1 << (y - floor)) != 0;
        }

        int uniformBottom(int y) {
            int mask = column();
            int changes = (mask ^ (mask >>> 1)) & ((1 << (y - floor)) - 1);
            return changes == 0 ? Integer.MIN_VALUE : floor + 32 - Integer.numberOfLeadingZeros(changes);
        }
    }

    public record NoiseRange(DoubleSupplier noise, double min, double max) implements BooleanSupplier {
        @Override public boolean get() {
            return matches(noise.getAsDouble());
        }

        boolean matches(double value) {
            return value >= min && value <= max;
        }
    }

    public record WaterHeight(MaterialRuleContext context, int offset, int multiplier, boolean addStoneDepth)
            implements BooleanSupplier {
        public static final boolean PLAIN = WorldgenMixins.unmodified(MaterialRuleContext.class,
                "getFluidHeight", "getBlockY", "getStoneDepthAbove", "getRunDepth");

        boolean matches(int water, int level) {
            return water == Integer.MIN_VALUE || level >= water + offset + context.getRunDepth() * multiplier;
        }

        @Override public boolean get() {
            return matches(context.getFluidHeight(), context.getBlockY() + (addStoneDepth ? context.getStoneDepthAbove() : 0));
        }
    }
}
