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

package com.ishland.c2me.opts.worldgen.vanilla.common.ore;

import com.ishland.c2me.base.common.util.ContentVersion;
import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.common.fluid.DryState;
import com.ishland.c2me.opts.worldgen.general.mixin.region.BlockPaletteAccess;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PillarBlock;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.structure.rule.TagMatchRuleTest;
import net.minecraft.util.collection.EmptyPaletteStorage;
import net.minecraft.util.collection.PackedIntegerArray;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.ArrayPalette;
import net.minecraft.world.chunk.BiMapPalette;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.IdListPalette;
import net.minecraft.world.chunk.PaletteProvider;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.light.ChunkLightProvider;
import net.minecraft.world.gen.feature.util.BlockReplacement;

import java.util.List;

final class RockSpans {
    private static final Class<?> VANILLA_TARGETS = List.of(Boolean.TRUE).getClass();
    private static final boolean PLAIN = WorldgenMixins.unmodified(TagMatchRuleTest.class, "test", "tag")
            & WorldgenMixins.unmodified(BlockState.class, "getBlock", "isIn", "getRegistryEntry", "isAir", "hasRandomTicks", "getFluidState")
            & WorldgenMixins.unmodified(PillarBlock.class, "getRegistryEntry")
            & WorldgenMixins.unmodified(RegistryEntry.Reference.class, "isIn")
            & WorldgenMixins.unmodified(BlockPos.Mutable.class, "set")
            & WorldgenMixins.unmodified(ChunkSection.class, "getBlockState", "setBlockState", "getBlockStateContainer")
            & WorldgenMixins.unmodified(PalettedContainer.class, "get", "swap", "swapUnsafe", "fillUnsafe", "onResize", "getCompatibleData")
            & WorldgenMixins.unmodified(PalettedContainer.Data.class, "palette", "storage", "importFrom")
            & WorldgenMixins.unmodified(ArrayPalette.class, "index", "get")
            & WorldgenMixins.unmodified(BiMapPalette.class, "index", "get")
            & WorldgenMixins.unmodified(IdListPalette.class, "index", "get")
            & WorldgenMixins.unmodified(PackedIntegerArray.class, "get", "set", "swap")
            & WorldgenMixins.unmodified(EmptyPaletteStorage.class, "get", "set", "swap")
            & WorldgenMixins.unmodified(PaletteProvider.class.getNestMembers());

    private RockSpans() {}

    static BlockState output(List<BlockReplacement> targets, float discard) {
        if (!PLAIN || !(discard <= 0.0F)) return null;
        if (targets.getClass() != VANILLA_TARGETS || targets.size() != 1) return null;
        BlockReplacement target = targets.getFirst();
        return target.target() instanceof TagMatchRuleTest test && test.tag() == BlockTags.BASE_STONE_OVERWORLD
                && countsAsRock(target.state()) ? target.state() : null;
    }

    static PalettedContainer<BlockState> container(ChunkSection section) {
        if (section.getClass() != ChunkSection.class) return null;
        PalettedContainer<BlockState> container = section.getBlockStateContainer();
        if (container.getClass() != PalettedContainer.class) return null;
        PalettedContainer.Data<?> data = ((BlockPaletteAccess) container).c2me$blockData();
        return data.palette().getClass() == ArrayPalette.class && data.storage().getClass() == PackedIntegerArray.class
                ? container : null;
    }

    /** A single pure tag rule can look ahead within the locked section without observing its own writes. */
    static boolean write(ChunkSection section, PalettedContainer<BlockState> blocks,
                         int x, int z, int from, int to, BlockState output) {
        boolean placed = false;
        int start = -1;
        BlockState last = null;
        boolean matches = false, sameCounts = false;
        boolean changesLight = false; // whether some state filled over lights differently from the output
        for (int y = from; y <= to; y++) {
            BlockState state = section.getBlockState(x, y, z);
            if (state != last) {
                // A custom block or state can intercept the tag lookup. Commit prior writes before asking it.
                boolean pure = plainTag(state);
                if (!pure && start >= 0) {
                    fill(blocks, x, start, z, y - 1, output, changesLight);
                    start = -1;
                    placed = true;
                }
                last = pure ? state : null;
                matches = state.isIn(BlockTags.BASE_STONE_OVERWORLD);
                sameCounts = pure && matches && countsAsRock(state);
                if (sameCounts) changesLight |= ChunkLightProvider.needsLightUpdate(state, output);
            }
            if (sameCounts) {
                if (start < 0) start = y;
                continue;
            }
            if (start >= 0) {
                fill(blocks, x, start, z, y - 1, output, changesLight);
                start = -1;
                placed = true;
            }
            if (matches) {
                section.setBlockState(x, y, z, output, false);
                placed = true;
            }
        }
        if (start >= 0) {
            fill(blocks, x, start, z, to, output, changesLight);
            placed = true;
        }
        return placed;
    }

    // The states filled over are known here: the container need not read them again to count the write.
    private static void fill(PalettedContainer<BlockState> blocks, int x, int from, int z, int to, BlockState output,
                             boolean changesLight) {
        if (!changesLight && (Object) blocks instanceof ContentVersion counted) counted.c2me$expectHarmlessFill();
        blocks.fillUnsafe(x, from, z, x, to, z, output);
    }

    private static boolean plainTag(BlockState state) {
        if (state.getClass() != BlockState.class) return false;
        Block block = state.getBlock();
        return block.getClass() == Block.class || block == Blocks.DEEPSLATE && block.getClass() == PillarBlock.class;
    }

    private static boolean countsAsRock(BlockState state) {
        if (state.getClass() != BlockState.class) return false;
        // Fabric counts the three air blocks by identity, vanilla by isAir().
        Block block = state.getBlock();
        return !state.isAir() && block != Blocks.AIR && block != Blocks.CAVE_AIR && block != Blocks.VOID_AIR
                && !state.hasRandomTicks() && DryState.known(state.getFluidState());
    }
}
