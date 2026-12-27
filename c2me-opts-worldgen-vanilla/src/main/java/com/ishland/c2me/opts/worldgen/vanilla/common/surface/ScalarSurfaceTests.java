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
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.gen.surfacebuilder.BooleanSupplier;
import net.minecraft.world.gen.surfacebuilder.MaterialRuleContext;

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
            int y = context.getBlockY();
            return y <= floor || (y < ceiling && transition.get());
        }
    }

    public static BooleanSupplier waterHeight(MaterialRuleContext context, int offset, boolean addStoneDepth) {
        if (addStoneDepth) {
            return () -> {
                int water = context.getFluidHeight();
                return water == Integer.MIN_VALUE || context.getBlockY() + context.getStoneDepthAbove() >= water + offset;
            };
        }
        return () -> {
            int water = context.getFluidHeight();
            return water == Integer.MIN_VALUE || context.getBlockY() >= water + offset;
        };
    }
}
