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

package com.ishland.c2me.threading.lighting;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.collection.EmptyPaletteStorage;
import net.minecraft.util.collection.PackedIntegerArray;
import net.minecraft.util.collection.PaletteStorage;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.Palette;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.light.ChunkLightProvider;

import java.util.Arrays;

/**
 * ChunkSkyLight.refreshSurfaceY a section layer at a time, reading each block state's light
 * properties once per palette entry. Column index is x + 16 * z.
 */
public final class SkySources {
    private SkySources() {}

    private static final byte KNOWN = 1;
    private static final byte OPAQUE = 2;
    private static final byte SHAPED = 4;

    /** The lowest sky light source height of every column, or null if a section cannot be read directly. */
    public static int[] find(Chunk chunk, int minY) {
        final int highest = chunk.getHighestNonEmptySection();
        final int[] surface = new int[256];
        Arrays.fill(surface, minY);
        if (highest == -1) return surface;

        final BlockState air = Blocks.AIR.getDefaultState();
        final BlockState[] above = new BlockState[256];
        Arrays.fill(above, air);
        final boolean[] aboveShaped = new boolean[256];
        final boolean[] done = new boolean[256];
        int columns = 256;
        final ChunkSection[] sections = chunk.getSectionArray();
        for (int s = highest; s >= 0 && columns != 0; s--) {
            final ChunkSection section = sections[s];
            if (section.isEmpty()) {
                Arrays.fill(above, air);
                Arrays.fill(aboveShaped, false);
                continue;
            }
            if (section.getClass() != ChunkSection.class
                    || section.getBlockStateContainer().getClass() != PalettedContainer.class) return null;
            final var data = section.getBlockStateContainer().data;
            final PaletteStorage storage = data.storage();
            if (storage.getClass() != PackedIntegerArray.class && storage.getClass() != EmptyPaletteStorage.class) {
                return null;
            }
            @SuppressWarnings("unchecked")
            final Palette<BlockState> palette = (Palette<BlockState>) data.palette();
            final byte[] traits = new byte[1 << storage.getElementBits()];
            final BlockState[] states = new BlockState[traits.length];
            final int bottom = chunk.sectionIndexToCoord(s) << 4;
            for (int y = 15; y >= 0 && columns != 0; y--) {
                for (int column = 0; column < 256; column++) {
                    if (done[column]) continue;
                    final int id = storage.get(y << 8 | column);
                    int trait = traits[id];
                    if (trait == 0) {
                        final BlockState state = states[id] = palette.get(id);
                        trait = traits[id] = (byte) (KNOWN | (state.getOpacity() != 0 ? OPAQUE : 0)
                                | (state.isOpaque() && state.hasSidedTransparency() ? SHAPED : 0));
                    }
                    final BlockState state = states[id];
                    final boolean shaped = (trait & SHAPED) != 0;
                    // Two blocks without occlusion shapes never close the face between them.
                    if ((trait & OPAQUE) != 0 || (shaped || aboveShaped[column]) && VoxelShapes.unionCoversFullCube(
                            ChunkLightProvider.getOpaqueShape(above[column], Direction.DOWN),
                            ChunkLightProvider.getOpaqueShape(state, Direction.UP))) {
                        surface[column] = bottom + y + 1;
                        done[column] = true;
                        columns--;
                    } else {
                        above[column] = state;
                        aboveShaped[column] = shaped;
                    }
                }
            }
        }
        return surface;
    }
}
