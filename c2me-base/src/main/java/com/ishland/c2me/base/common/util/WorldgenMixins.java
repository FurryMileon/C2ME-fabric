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

package com.ishland.c2me.base.common.util;

import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

/** Eligibility check for paths that replace several vanilla calls with a single read. */
public final class WorldgenMixins {
    private WorldgenMixins() {}

    public static boolean unmodified(Class<?>... types) {
        try {
            for (Class<?> type : types) {
                for (var method : type.getDeclaredMethods()) {
                    var origin = method.getDeclaredAnnotation(MixinMerged.class);
                    if (origin != null && !allowed(origin.mixin())) return false;
                }
            }
            return true;
        } catch (LinkageError | TypeNotPresentException unavailable) {
            return false;
        }
    }

    private static boolean allowed(String name) {
        return switch (name) {
            case "com.ishland.c2me.opts.worldgen.general.mixin.fluid.MixinDryWrite",
                 "com.ishland.c2me.opts.worldgen.general.mixin.fluid.MixinDryColumn",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.surface.MixinChunkTerrainBuilder",
                 "com.ishland.c2me.opts.worldgen.general.mixin.density.MixinUpscaleSampler",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.crown.BitSetShapeAccess",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.crown.MixinTreeFeature",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.crown.MixinStructureTemplate",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.disk.MixinDiskFeature",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.spring.MixinSpringFeature",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.geode.MixinGeodeFeature",
                 "com.ishland.c2me.opts.worldgen.general.mixin.random_instances.MixinRedirectAtomicSimpleRandom",
                 "com.ishland.c2me.opts.worldgen.general.mixin.quart.MixinQuartClimateBuffers",
                 "com.ishland.c2me.opts.math.mixin.blend.MixinBlendLimits",
                 "com.ishland.c2me.opts.math.mixin.lattice.MixinSmearedPerlinNoise",
                 "com.ishland.c2me.opts.worldgen.general.mixin.blend.MixinBlendFactory",
                 "com.ishland.c2me.opts.worldgen.general.mixin.blend.MixinBlendedVolume",
                 "com.ishland.c2me.opts.worldgen.general.mixin.region.MixinNearbyRegion",
                 "com.ishland.c2me.opts.worldgen.general.mixin.border.MixinUnshiftedSampler",
                 "com.ishland.c2me.opts.worldgen.general.mixin.cave.MixinPerlinStack",
                 "com.ishland.c2me.opts.math.mixin.lattice.MixinPerlinNoise",
                 "com.ishland.c2me.opts.worldgen.general.mixin.density.MixinDensityVolume",
                 "com.ishland.c2me.opts.worldgen.general.mixin.shift.NoiseOffsets",
                 "com.ishland.c2me.opts.natives_math.mixin.MixinLatticedNoiseSampler",
                 "com.ishland.c2me.opts.natives_math.mixin.MixinSampleBuffer",
                 "com.ishland.c2me.base.mixin.access.IInterpolatedNoiseSampler",
                 "com.ishland.c2me.base.mixin.access.IMultiNoiseBiomeSource",
                 "com.ishland.c2me.fixes.worldgen.threading_issues.mixin.threading.MixinStructure",
                 "com.ishland.c2me.base.mixin.access.ICompositeNoiseSampler",
                 "com.ishland.c2me.base.mixin.access.ILatticedNoiseSampler",
                 "com.ishland.c2me.base.mixin.access.IPerlinNoiseSampler",
                 "com.ishland.c2me.base.mixin.access.ISampleBuffer",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.sculk.MixinSculkCursors",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.sculk.ChargeCursorAccess",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.sculk.MixinSculkPlacement",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.ceiling.MixinWorldGenRegionHeightSearch",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.ceiling.HeightmapAccess",
                 "com.ishland.c2me.opts.worldgen.general.mixin.region.MixinWorldGenRegion",
                 "com.ishland.c2me.opts.worldgen.general.mixin.palette.MixinPalettedContainer",
                 "com.ishland.c2me.opts.worldgen.general.mixin.palette.MixinLinearPalette",
                 "com.ishland.c2me.opts.worldgen.general.mixin.region.BlockPaletteAccess",
                 "com.ishland.c2me.opts.worldgen.general.mixin.region.HeightOwner",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.snow.MixinEnvironmentScanPlacement",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.snow.MatchingBlockTagPredicateAccess",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.snow.StateTestingPredicateAccess",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.disk.DiskTargetAccess",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.snow.SturdyAccess",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.lichen.MixinMultifaceGrowthFeature",
                 "com.ishland.c2me.opts.allocs.mixin.ore.MixinBulkSectionAccess",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.dungeon.MixinMonsterRoomFeature",
                 "com.ishland.c2me.opts.allocs.mixin.predicates.MixinOffsetPredicate",
                 "com.ishland.c2me.opts.allocs.mixin.MixinUtil",
                 "com.ishland.c2me.base.mixin.access.IWorld",
                 "com.ishland.c2me.fixes.worldgen.threading_issues.mixin.threading.MixinServerWorld",
                 "com.ishland.c2me.fixes.worldgen.threading_issues.mixin.threading_detections.random_instances.MixinWorld",
                 "com.ishland.c2me.notickvd.mixin.MixinWorld",
                 "com.ishland.c2me.opts.scheduling.mixin.mid_tick_chunk_tasks.MixinServerWorld",
                 "com.ishland.c2me.opts.scheduling.mixin.mid_tick_chunk_tasks.MixinWorld",
                 "com.ishland.c2me.opts.scheduling.mixin.shutdown.MixinServerWorld",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.tlcache.MixinBlock",
                 "com.ishland.c2me.rewrites.chunksystem.mixin.sync_entities.MixinServerWorld",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.sculk.MixinWorldgenSpread",
                 "com.ishland.c2me.fixes.worldgen.threading_issues.mixin.threading.MixinChunkRegion",
                 "com.ishland.c2me.fixes.worldgen.threading_issues.mixin.threading_detections.readonly_protection.MixinChunkRegion",
                 "com.ishland.c2me.rewrites.chunksystem.mixin.async_serialization.MixinChunkRegion",
                 "com.ishland.c2me.rewrites.chunksystem.mixin.async_serialization.MixinProtoChunk",
                 "com.ishland.c2me.base.mixin.access.IChunkSection" -> true;
            default -> false;
        };
    }
}
