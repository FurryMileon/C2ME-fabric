// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.sculk;

import com.ishland.c2me.opts.worldgen.kernels.readzone.RegionView;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.MultifaceSpreader;
import net.minecraft.world.level.block.SculkSpreader;
import net.minecraft.world.level.block.SculkVeinBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.material.EmptyFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;

/** Do not skip a read or a level event if a mod can observe it. Resolve once, off the placement loop. */
public final class WorldgenHooks {
    private WorldgenHooks() {}

    private static final boolean PLAIN_REGION = RegionView.unmodified(WorldGenRegion.class, WorldGenLevel.class,
            LevelAccessor.class, BlockPos.class, Vec3i.class, MultifaceBlock.class);
    public static final boolean PLAIN_EVENTS = PLAIN_REGION
            && RegionView.unmodified(SculkSpreader.class, SculkSpreader.ChargeCursor.class);
    public static final boolean PLAIN_READS = PLAIN_REGION && plainVeinConfig()
            && RegionView.unmodified(LevelReader.class, MultifaceSpreader.DefaultSpreaderConfig.class,
                    LevelChunkSection.class, PalettedContainer.class, StateHolder.class, BlockState.class,
                    BlockBehaviour.BlockStateBase.class, FluidState.class, Fluid.class, EmptyFluid.class);

    private static boolean plainVeinConfig() {
        try {
            return RegionView.unmodified(SculkVeinBlock.class.getDeclaredClasses());
        } catch (LinkageError | TypeNotPresentException unavailable) {
            return false;
        }
    }
}
