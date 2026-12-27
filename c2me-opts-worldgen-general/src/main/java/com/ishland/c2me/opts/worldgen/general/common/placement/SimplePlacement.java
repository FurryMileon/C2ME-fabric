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

package com.ishland.c2me.opts.worldgen.general.common.placement;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.gen.feature.Feature;
import net.minecraft.world.gen.feature.FeaturePlacementContext;
import net.minecraft.world.gen.placementmodifier.AbstractConditionalPlacementModifier;
import net.minecraft.world.gen.placementmodifier.AbstractCountPlacementModifier;
import net.minecraft.world.gen.placementmodifier.BiomePlacementModifier;
import net.minecraft.world.gen.placementmodifier.BlockFilterPlacementModifier;
import net.minecraft.world.gen.placementmodifier.CountPlacementModifier;
import net.minecraft.world.gen.placementmodifier.EnvironmentScanPlacementModifier;
import net.minecraft.world.gen.placementmodifier.HeightRangePlacementModifier;
import net.minecraft.world.gen.placementmodifier.HeightmapPlacementModifier;
import net.minecraft.world.gen.placementmodifier.NoiseBasedCountPlacementModifier;
import net.minecraft.world.gen.placementmodifier.NoiseThresholdCountPlacementModifier;
import net.minecraft.world.gen.placementmodifier.OffsetPlacementModifier;
import net.minecraft.world.gen.placementmodifier.PlacementModifier;
import net.minecraft.world.gen.placementmodifier.RarityFilterPlacementModifier;
import net.minecraft.world.gen.placementmodifier.SquarePlacementModifier;
import net.minecraft.world.gen.placementmodifier.SurfaceThresholdFilterPlacementModifier;
import net.minecraft.world.gen.placementmodifier.SurfaceWaterDepthFilterPlacementModifier;

import java.util.List;
import java.util.function.Consumer;

/** A count repeats the same position; all other supported modifiers produce at most one output. */
public final class SimplePlacement implements Consumer<BlockPos> {
    public interface Owner {
        SimplePlacement c2me$getDecoration();
        void c2me$setDecoration(SimplePlacement decoration);
    }

    private static final Class<?> IMMUTABLE_LIST = List.of().getClass();
    private static final Class<?> SHORT_LIST = List.of(0).getClass();
    private static final boolean PLAIN = WorldgenMixins.unmodified(AbstractCountPlacementModifier.class,
            CountPlacementModifier.class, NoiseThresholdCountPlacementModifier.class, SquarePlacementModifier.class,
            HeightRangePlacementModifier.class, HeightmapPlacementModifier.class, OffsetPlacementModifier.class,
            RarityFilterPlacementModifier.class, BlockFilterPlacementModifier.class,
            SurfaceWaterDepthFilterPlacementModifier.class, SurfaceThresholdFilterPlacementModifier.class,
            NoiseBasedCountPlacementModifier.class, EnvironmentScanPlacementModifier.class, FeaturePlacementContext.class)
            & WorldgenMixins.unmodified(BlockPos.class, BlockPos.Mutable.class);

    private final SectionBiomeAgreement biomes = new SectionBiomeAgreement();
    private BlockPos scanned;

    @Override
    public void accept(BlockPos result) {
        scanned = result;
    }

    public static boolean supports(List<PlacementModifier> chain) {
        // The codec uses List.copyOf. Never pre-read a custom list, or keep executing a plan that can change
        // under a callback. Bound the stack even for data packs with many consecutive count modifiers.
        if (!PLAIN || (chain.getClass() != IMMUTABLE_LIST && chain.getClass() != SHORT_LIST) || chain.size() > 10) return false;
        for (int i = 0; i < chain.size(); i++) {
            PlacementModifier modifier = chain.get(i);
            if (!(modifier instanceof CountPlacementModifier || modifier instanceof NoiseThresholdCountPlacementModifier
                    || modifier instanceof NoiseBasedCountPlacementModifier || modifier instanceof EnvironmentScanPlacementModifier
                    || modifier instanceof SurfaceThresholdFilterPlacementModifier
                    || modifier instanceof HeightRangePlacementModifier || modifier instanceof HeightmapPlacementModifier
                    || modifier instanceof OffsetPlacementModifier || modifier instanceof RarityFilterPlacementModifier
                    || modifier instanceof BlockFilterPlacementModifier || modifier instanceof SurfaceWaterDepthFilterPlacementModifier
                    || modifier != null && (modifier.getClass() == SquarePlacementModifier.class
                    || modifier.getClass() == BiomePlacementModifier.class))) return false;
        }
        return true;
    }

    public boolean place(List<PlacementModifier> chain, int index, FeaturePlacementContext context,
                         Feature feature, Random random, BlockPos pos) {
        while (index < chain.size()) {
            PlacementModifier modifier = chain.get(index++);
            if (modifier instanceof AbstractCountPlacementModifier count) {
                // Vanilla pushes the repeated positions in reverse and pops one at a time. Draw the count
                // once, then finish each branch (including generation) before drawing the next branch.
                int copies = count.getCount(random, pos);
                boolean placed = false;
                for (int i = 0; i < copies; i++) placed |= place(chain, index, context, feature, random, pos);
                return placed;
            } else if (modifier instanceof SquarePlacementModifier) {
                int x = random.nextInt(16) + pos.getX();
                int z = random.nextInt(16) + pos.getZ();
                int y = pos.getY();
                if (index < chain.size() && chain.get(index) instanceof HeightRangePlacementModifier range) {
                    y = range.height().get(random, context.verticalAnchorContext());
                    index++;
                }
                pos = new BlockPos(x, y, z);
            } else if (modifier instanceof HeightRangePlacementModifier range) {
                pos = pos.withY(range.height().get(random, context.verticalAnchorContext()));
            } else if (modifier instanceof HeightmapPlacementModifier map) {
                int x = pos.getX(), z = pos.getZ();
                int y = context.getTopY(map.heightmap(), x, z);
                if (y <= context.getBottomY()) return false;
                pos = new BlockPos(x, y, z);
            } else if (modifier instanceof OffsetPlacementModifier offset) {
                pos = pos.add(offset.x().get(random), offset.y().get(random), offset.z().get(random));
            } else if (modifier instanceof EnvironmentScanPlacementModifier scan) {
                // Scan emits a mutable position once, or no position. Preserve its identity.
                scan.modify(context, random, pos, this);
                if (scanned == null) return false;
                pos = scanned;
                scanned = null;
            } else {
                if (modifier instanceof BiomePlacementModifier) {
                    int verdict = biomes.test(context, pos.getX(), pos.getY(), pos.getZ());
                    if (verdict == SectionBiomeAgreement.ALL) continue;
                    if (verdict == SectionBiomeAgreement.NONE) return false;
                }
                if (!((AbstractConditionalPlacementModifier) modifier).shouldPlace(context, random, pos)) return false;
            }
        }
        return feature.generate(context.world(), context.generator(), random, pos);
    }
}
