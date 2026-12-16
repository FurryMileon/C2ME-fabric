// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.readzone;

import com.ishland.c2me.opts.worldgen.kernels.readzone.mixin.BlockPaletteAccess;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.CrudeIncrementalIntIdentityHashBiMap;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.util.ZeroBitStorage;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.dimension.DimensionType;

/** A short-lived proof for a read, not a cache of block states across placements. */
public final class FeatureReads {
    private FeatureReads() {}

    public static final boolean PLAIN = RegionView.unmodified(WorldGenRegion.class, WorldGenLevel.class,
            ServerLevel.class, ServerLevelAccessor.class, Level.class, LevelAccessor.class, CommonLevelAccessor.class,
            LevelReader.class, LevelHeightAccessor.class, BlockGetter.class, DimensionType.class, BlockPos.class,
            BlockPos.MutableBlockPos.class, SectionPos.class, Vec3i.class, Direction.class, LevelChunkSection.class,
            PalettedContainer.class, Strategy.class, SimpleBitStorage.class, ZeroBitStorage.class, SingleValuePalette.class,
            LinearPalette.class, HashMapPalette.class, GlobalPalette.class, CrudeIncrementalIntIdentityHashBiMap.class,
            IdMapper.class, StateHolder.class, BlockState.class, BlockBehaviour.BlockStateBase.class, Block.class,
            AirBlock.class, TypedInstance.class, Holder.Reference.class, Holder.Direct.class);

    public static boolean plainSection(LevelChunkSection section) {
        if (section.getClass() != LevelChunkSection.class) return false;
        var states = section.getStates();
        if (states.getClass() != PalettedContainer.class) return false;
        var strategy = ((BlockPaletteAccess) states).c2me$blockStrategy();
        return strategy.getClass().getNestHost() == Strategy.class && strategy.countPerAxis() == 16
                && strategy.globalMap() == Block.BLOCK_STATE_REGISTRY;
    }
}
