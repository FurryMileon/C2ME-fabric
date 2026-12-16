// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.window;

import com.ishland.c2me.opts.worldgen.kernels.readzone.FeatureReads;
import com.ishland.c2me.opts.worldgen.kernels.readzone.RegionView;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceSpreader;
import net.minecraft.world.level.block.SculkSpreader;
import net.minecraft.world.level.block.SculkVeinBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** A FEATURES region owns its writable chunks. Keep their live section arrays, never a cached BlockState. */
public final class SectionWindow {
    private static final boolean PLAIN = FeatureReads.PLAIN && plainCallSites();

    private static boolean plainCallSites() {
        try {
            return RegionView.unmodified(SculkSpreader.ChargeCursor.class, SculkVeinBlock.class,
                    MultifaceSpreader.DefaultSpreaderConfig.class)
                    && RegionView.unmodified(SculkVeinBlock.class.getDeclaredClasses());
        } catch (LinkageError | TypeNotPresentException unavailable) {
            return false;
        }
    }

    private final int x0, z0, minY, height;
    private final LevelChunkSection[][] columns = new LevelChunkSection[9][];

    private SectionWindow(WorldGenRegion world, int centerX, int centerZ) {
        x0 = centerX - 1;
        z0 = centerZ - 1;
        minY = world.getMinY();
        height = world.getHeight();
        RegionView snapshot = (RegionView) world;
        for (int dz = 0; dz < 3; dz++) {
            for (int dx = 0; dx < 3; dx++) {
                var chunk = snapshot.c2me$featureChunk(x0 + dx, z0 + dz);
                if (chunk != null) columns[dz * 3 + dx] = chunk.getSections();
            }
        }
    }

    public static SectionWindow create(WorldGenRegion world, int radius, int x, int z) {
        if (radius < 1 || world.getClass() != WorldGenRegion.class || !PLAIN
                || ((RegionView) world).c2me$featureChunk(x, z) == null || (world.getMinY() & 15) != 0) return null;
        return new SectionWindow(world, x, z);
    }

    public static BlockState query(BlockGetter world, BlockPos pos, Operation<BlockState> original) {
        if (world != null && world.getClass() == WorldGenRegion.class && world instanceof WindowOwner owner) {
            var window = owner.c2me$sectionWindow();
            if (window != null) {
                var state = window.read(pos);
                if (state != null) return state;
            }
        }
        return original.call(world, pos);
    }

    public BlockState read(BlockPos pos) {
        if (pos == null || (pos.getClass() != BlockPos.class && pos.getClass() != BlockPos.MutableBlockPos.class)) return null;
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        int dx = (x >> 4) - x0, dz = (z >> 4) - z0;
        if (Integer.compareUnsigned(dx, 3) >= 0 || Integer.compareUnsigned(dz, 3) >= 0) return null;
        var sections = columns[dz * 3 + dx];
        if (sections == null || Integer.compareUnsigned(y - minY, height) >= 0) return null;
        // Re-read the array entry on every access. Section replacement, even inside
        // a nested placement, is visible without tracking a list of write sites.
        LevelChunkSection section = sections[(y - minY) >>> 4];
        if (section.getClass() != LevelChunkSection.class) return null;
        return section.hasOnlyAir() ? Blocks.AIR.defaultBlockState() : section.getBlockState(x & 15, y & 15, z & 15);
    }
}
