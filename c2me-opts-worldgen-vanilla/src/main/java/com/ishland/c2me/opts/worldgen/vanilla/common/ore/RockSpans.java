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
import com.ishland.c2me.opts.worldgen.general.common.region.FeatureReads;
import com.ishland.c2me.opts.worldgen.general.common.region.SectionData;
import com.ishland.c2me.opts.worldgen.vanilla.common.terrain.SectionWrites;
import com.ishland.c2me.opts.worldgen.vanilla.mixin.ore.OreTagAccess;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import it.unimi.dsi.fastutil.objects.ReferenceSet;
import net.minecraft.block.AirBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PillarBlock;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.structure.rule.TagMatchRuleTest;
import net.minecraft.util.collection.PackedIntegerArray;
import net.minecraft.world.chunk.ArrayPalette;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.light.ChunkLightProvider;
import net.minecraft.world.gen.feature.util.BlockReplacement;

import java.util.List;

final class RockSpans {
    private static final Class<?> VANILLA_TARGETS = List.of(Boolean.TRUE).getClass();
    private static final Class<?> MULTIPLE_TARGETS = List.of().getClass();
    private static final boolean PLAIN = FeatureReads.PLAIN
            && WorldgenMixins.unmodified(TagMatchRuleTest.class, "test", "tag")
            & WorldgenMixins.unmodifiedIncludingAdditions(RegistryEntry.Reference.class)
            & WorldgenMixins.unmodified(ReferenceOpenHashSet.class)
            & WorldgenMixins.unmodified(BlockState.class, "hasRandomTicks", "getOpacity", "getLuminance", "hasSidedTransparency")
            & WorldgenMixins.unmodified(ChunkLightProvider.class, "needsLightUpdate")
            & WorldgenMixins.unmodified(PillarBlock.class, "getRegistryEntry")
            & SectionWrites.SUPPORTED
            & WorldgenMixins.unmodified(PalettedContainer.class, "swap", "swapUnsafe", "fillUnsafe", "onResize", "getCompatibleData");

    // Within one placement the output is fixed. Remember only a successful, light-neutral rock replacement.
    private BlockState source;
    private ReferenceSet<?> sourceTags;

    void clear() {
        source = null;
        sourceTags = null;
    }

    static int tagPrefix(List<BlockReplacement> targets) {
        if (!PLAIN || targets.getClass() != VANILLA_TARGETS && targets.getClass() != MULTIPLE_TARGETS) return 0;
        int n = 0;
        while (n < targets.size()) {
            BlockReplacement target = targets.get(n);
            if (target == null || !(target.target() instanceof TagMatchRuleTest)) break;
            n++;
        }
        return n;
    }

    static BlockReplacement firstTag(List<BlockReplacement> targets, int count, ReferenceSet<?> tags) {
        for (int i = 0; i < count; i++) {
            BlockReplacement target = targets.get(i);
            if (tags.contains(((TagMatchRuleTest) target.target()).tag())) return target;
        }
        return null;
    }

    static BlockState output(List<BlockReplacement> targets, float discard) {
        if (!PLAIN || !(discard <= 0.0F)) return null;
        if (targets.getClass() != VANILLA_TARGETS || targets.size() != 1) return null;
        BlockReplacement target = targets.getFirst();
        return target.target() instanceof TagMatchRuleTest test && test.tag() == BlockTags.BASE_STONE_OVERWORLD
                && countsAsRock(target.state()) ? target.state() : null;
    }

    /** Returns -1 to run the regular block loop, 0 for a miss and 1 for a successful write. */
    @SuppressWarnings("unchecked")
    int write(ChunkSection section, int x, int z, int from, int to, BlockState output) {
        if (!FeatureReads.plainSection(section)) return -1;
        PalettedContainer<BlockState> blocks = section.getBlockStateContainer();
        var data = SectionData.snapshot(blocks);
        if (data == null || !(data.storage() instanceof PackedIntegerArray bits) || bits.getClass() != PackedIntegerArray.class
                || bits.getElementBits() != 4 || bits.getSize() != 4096 || data.palette().getClass() != ArrayPalette.class) return -1;
        var palette = (ArrayPalette<BlockState>) data.palette();
        long[] words = bits.getData();
        int shift = x << 2;

        // A pure tag and no exposure roll: choose cells before changing the palette. If any test could
        // call custom code, start again with the original sequence of reads, tests and writes.
        int hits = 0, lastId = -1;
        boolean matches = false, changesLight = false;
        for (int y = from; y <= to; y++) {
            int id = (int) (words[y << 4 | z] >>> shift) & 15;
            if (id != lastId) {
                lastId = id;
                if (id >= palette.getSize()) return -1;
                BlockState state = palette.get(id);
                ReferenceSet<?> tags = binding(state);
                if (tags == null) return -1;
                matches = state == source && tags == sourceTags;
                if (!matches) {
                    matches = tags.contains(BlockTags.BASE_STONE_OVERWORLD);
                    if (!matches) continue;
                    if (!countsAsRock(state)) return -1;
                    if (ChunkLightProvider.needsLightUpdate(state, output)) changesLight = true;
                    else {
                        source = state;
                        sourceTags = tags;
                    }
                }
                if (!SectionWrites.sameFlags(state, output)) return -1;
            }
            if (matches) hits |= 1 << y;
        }
        if (hits == 0) return 0;
        if (!SectionWrites.unobserved(section)) return -1;

        // Adding the output happens at the first actual write. Decline a resize: the regular setter
        // will install the new storage. Both states are dry, non-air and never tick, so counts stand.
        ContentVersion version = (Object) blocks instanceof ContentVersion counted ? counted : null;
        if (version != null) version.c2me$beginWrite();
        int index = palette.index(output, (width, value) -> -1);
        if (index < 0) {
            if (version != null) version.c2me$endWrite(ContentVersion.NOTHING);
            if (hits != (2 << to) - (1 << from)) return -1;
            if (!changesLight && version != null) version.c2me$expectHarmlessFill();
            blocks.fillUnsafe(x, from, z, x, to, z, output);
            return 1;
        }
        long mask = ~(15L << shift);
        long nibble = (long) index << shift;
        do {
            int word = Integer.numberOfTrailingZeros(hits) << 4 | z;
            words[word] = words[word] & mask | nibble;
            hits &= hits - 1;
        } while (hits != 0);
        if (version != null) version.c2me$endWrite(changesLight ? ContentVersion.EVERYWHERE : ContentVersion.NOTHING);
        return 1;
    }

    // Each setTags call installs a fresh identity set. Checking its identity also invalidates hits
    // when a callback rebinds the tags during placement, without keeping any registry between veins.
    static ReferenceSet<?> binding(BlockState state) {
        if (state == null || state.getClass() != BlockState.class) return null;
        Block block = state.getBlock();
        if (block.getClass() != Block.class && block.getClass() != AirBlock.class
                && !(block == Blocks.DEEPSLATE && block.getClass() == PillarBlock.class)) return null;
        var holder = state.getRegistryEntry();
        if (holder.getClass() != RegistryEntry.Reference.class || !(holder instanceof OreTagAccess access)) return null;
        ReferenceSet<?> tags = access.c2me$oreTags();
        return tags != null && tags.getClass() == ReferenceOpenHashSet.class ? tags : null;
    }

    private static boolean countsAsRock(BlockState state) {
        if (state.getClass() != BlockState.class) return false;
        // Fabric counts the three air blocks by identity, vanilla by isAir().
        Block block = state.getBlock();
        return !state.isAir() && block != Blocks.AIR && block != Blocks.CAVE_AIR && block != Blocks.VOID_AIR
                && !state.hasRandomTicks() && DryState.known(state.getFluidState());
    }
}
