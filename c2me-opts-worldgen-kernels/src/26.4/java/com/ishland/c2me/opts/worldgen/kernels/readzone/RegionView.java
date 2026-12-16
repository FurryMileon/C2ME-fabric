// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.readzone;

import net.minecraft.world.level.chunk.ProtoChunk;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

/** A generation snapshot is only a shortcut for EMPTY reads on the stock implementation. */
public interface RegionView {
    boolean c2me$plainProtoChunk(int chunkX, int chunkZ);
    ProtoChunk c2me$featureChunk(int chunkX, int chunkZ);

    static boolean unmodified(Class<?>... types) {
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
            case "com.ishland.c2me.opts.worldgen.kernels.sculk.mixin.MixinSculkCursors",
                 "com.ishland.c2me.opts.worldgen.kernels.sculk.mixin.ChargeCursorAccess",
                 "com.ishland.c2me.opts.worldgen.kernels.sculk.mixin.MixinSculkPlacement",
                 "com.ishland.c2me.opts.worldgen.kernels.window.mixin.MixinFeatureWindow",
                 "com.ishland.c2me.opts.worldgen.kernels.window.mixin.MixinSculkQueries",
                 "com.ishland.c2me.opts.worldgen.kernels.window.mixin.MixinVeinQueries",
                 "com.ishland.c2me.opts.worldgen.kernels.ceiling.mixin.MixinWorldGenRegionHeightSearch",
                 "com.ishland.c2me.opts.worldgen.kernels.ceiling.mixin.HeightmapAccess",
                 "com.ishland.c2me.opts.worldgen.kernels.readzone.mixin.MixinWorldGenRegion",
                 "com.ishland.c2me.opts.worldgen.kernels.palette.mixin.MixinPalettedContainer",
                 "com.ishland.c2me.opts.worldgen.kernels.hint.mixin.MixinLinearPalette",
                 "com.ishland.c2me.opts.worldgen.kernels.readzone.mixin.BlockPaletteAccess",
                 "com.ishland.c2me.opts.worldgen.kernels.readzone.mixin.HeightOwner",
                 "com.ishland.c2me.opts.worldgen.kernels.snow.mixin.MixinEnvironmentScanPlacement",
                 "com.ishland.c2me.opts.worldgen.kernels.snow.mixin.MatchingBlockTagPredicateAccess",
                 "com.ishland.c2me.opts.worldgen.kernels.snow.mixin.StateTestingPredicateAccess",
                 "com.ishland.c2me.opts.worldgen.kernels.snow.mixin.SturdyAccess",
                 "com.ishland.c2me.opts.worldgen.kernels.lichen.mixin.MixinMultifaceGrowthFeature",
                 "com.ishland.c2me.opts.worldgen.kernels.singleore.mixin.MixinBulkSectionAccess",
                 "com.ishland.c2me.opts.worldgen.kernels.dungeon.mixin.MixinMonsterRoomFeature",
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
                 "com.ishland.c2me.opts.worldgen.kernels.spread.mixin.MixinWorldgenSpread",
                 "com.ishland.c2me.fixes.worldgen.threading_issues.mixin.threading.MixinChunkRegion",
                 "com.ishland.c2me.fixes.worldgen.threading_issues.mixin.threading_detections.readonly_protection.MixinChunkRegion",
                 "com.ishland.c2me.rewrites.chunksystem.mixin.async_serialization.MixinChunkRegion",
                 "com.ishland.c2me.rewrites.chunksystem.mixin.async_serialization.MixinProtoChunk",
                 "com.ishland.c2me.base.mixin.access.IChunkSection" -> true;
            default -> false;
        };
    }
}
