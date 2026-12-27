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

package com.ishland.c2me.opts.worldgen.vanilla.mixin.terrain;

import com.ishland.c2me.base.common.util.ContentVersion;
import com.ishland.c2me.opts.worldgen.general.common.fluid.DryState;
import com.ishland.c2me.opts.worldgen.general.mixin.region.BlockPaletteAccess;
import com.ishland.c2me.opts.worldgen.vanilla.common.terrain.FillableSection;
import com.ishland.c2me.opts.worldgen.vanilla.common.terrain.SectionWrites;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.fluid.FluidState;
import net.minecraft.util.collection.PackedIntegerArray;
import net.minecraft.util.collection.PaletteStorage;
import net.minecraft.world.chunk.ArrayPalette;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.Palette;
import net.minecraft.world.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = ChunkSection.class, priority = 1000)
public abstract class MixinChunkSection implements FillableSection {
    @Shadow @Final private PalettedContainer<BlockState> blockStateContainer;
    @Shadow private short nonEmptyBlockCount;
    @Shadow private short nonEmptyFluidCount;
    @Shadow private short randomTickableBlockCount;
    @Shadow private short randomTickableFluidCount;

    @Override
    @SuppressWarnings("unchecked")
    public boolean c2me$fillSpan(int x, int z, int bottom, int top, BlockState state) {
        if (this.blockStateContainer.getClass() != PalettedContainer.class) return false;
        PalettedContainer.Data<BlockState> data = (PalettedContainer.Data<BlockState>)
                ((BlockPaletteAccess) this.blockStateContainer).c2me$blockData();
        Palette<BlockState> palette = data.palette();
        PaletteStorage storage = data.storage();
        if (palette.getClass() != ArrayPalette.class || storage.getClass() != PackedIntegerArray.class
                || storage.getElementBits() != 4 || palette.get(0) != Blocks.AIR.getDefaultState()) return false;
        if (!SectionWrites.sameFlags(Blocks.AIR.getDefaultState(), state)
                || !SectionWrites.unobserved((ChunkSection) (Object) this)) return false;
        // Fabric API counts air by identity where vanilla asks isAir(); leave what they disagree about to them.
        boolean air = state.isAir();
        if (air && !state.is(Blocks.AIR) && !state.is(Blocks.CAVE_AIR) && !state.is(Blocks.VOID_AIR)) return false;

        // index() already remembers the last state. Let it find or append the entry in
        // setBlockState order, reporting a full palette without resizing our storage.
        ContentVersion version = (Object) this.blockStateContainer instanceof ContentVersion counted ? counted : null;
        if (version != null) version.c2me$beginWrite();
        int index = palette.index(state, (bits, added) -> -1);
        if (index < 0) {
            if (version != null) version.c2me$endWrite(ContentVersion.NOTHING);
            return false;
        }

        // With 4 bits a word is one x row, so the span is one nibble in every sixteenth word.
        long[] words = storage.getData();
        int first = bottom << 4 | z;
        int last = top << 4 | z;
        long mask = 15L << (x << 2);
        long nibble = (long) index << (x << 2);
        for (int word = first; word <= last; word += 16) {
            long old = words[word];
            if ((old & mask) != 0L) {
                while ((word -= 16) >= first) words[word] &= ~mask;
                if (version != null) version.c2me$endWrite(ContentVersion.EVERYWHERE);
                return false;
            }
            words[word] = old | nibble;
        }
        if (version != null) version.c2me$endWrite(ContentVersion.EVERYWHERE);

        if (!air) {
            int blocks = top - bottom + 1;
            this.nonEmptyBlockCount += (short) blocks;
            if (state.hasRandomTicks()) this.randomTickableBlockCount += (short) blocks;
            FluidState fluid = state.getFluidState();
            if (!DryState.known(fluid) && !fluid.isEmpty()) {
                this.nonEmptyFluidCount += (short) blocks;
                if (fluid.hasRandomTicks()) this.randomTickableFluidCount += (short) blocks;
            }
        }
        return true;
    }
}
