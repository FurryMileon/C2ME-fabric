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

package com.ishland.c2me.opts.worldgen.vanilla.common.structure;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import net.minecraft.structure.pool.StructurePoolBasedGenerator;
import net.minecraft.util.function.BooleanBiFunction;
import net.minecraft.util.math.Box;
import net.minecraft.util.shape.ArrayVoxelShape;
import net.minecraft.util.shape.BitSetVoxelSet;
import net.minecraft.util.shape.DisjointPairList;
import net.minecraft.util.shape.FractionalDoubleList;
import net.minecraft.util.shape.FractionalPairList;
import net.minecraft.util.shape.IdentityPairList;
import net.minecraft.util.shape.SimplePairList;
import net.minecraft.util.shape.SimpleVoxelShape;
import net.minecraft.util.shape.VoxelSet;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import org.apache.commons.lang3.mutable.MutableObject;

import java.util.ArrayList;
import java.util.IdentityHashMap;

/** The generator only asks whether a contracted candidate sticks out of the remaining space, then
 * subtracts a whole box on acceptance. Keep the original space and the boxes subtracted from it
 * separately. All faces are integral or quarter offsets, much farther apart than the voxel epsilon. */
public final class JigsawSpace {
    public static final boolean PLAIN = WorldgenMixins.unmodifiedExcept(
            name -> name.equals("com.ishland.c2me.opts.worldgen.vanilla.mixin.structure.MixinStructurePoolGenerator"),
            StructurePoolBasedGenerator.class.getNestMembers())
            & WorldgenMixins.unmodified(VoxelShapes.class, VoxelShape.class, ArrayVoxelShape.class,
            SimpleVoxelShape.class, VoxelSet.class, BitSetVoxelSet.class, BooleanBiFunction.class,
            DisjointPairList.class, FractionalDoubleList.class, FractionalPairList.class,
            IdentityPairList.class, SimplePairList.class)
            & WorldgenMixins.unmodified(Box.class, "from", "intersects", "contract");

    // Confined to one placement. Siblings can share an outer space, while each parent can also
    // have its own interior space. MutableObject.equals follows the shape, not this identity.
    private final IdentityHashMap<MutableObject<VoxelShape>, ArrayList<Box>> holes = new IdentityHashMap<>();

    public boolean intersects(MutableObject<VoxelShape> owner, VoxelShape candidate) {
        ArrayList<Box> occupied = this.holes.get(owner);
        if (occupied == null || candidate.isEmpty()) return false;
        Box bounds = candidate.getBoundingBox();
        for (int i = 0; i < occupied.size(); i++) {
            if (occupied.get(i).intersects(bounds)) return true;
        }
        return false;
    }

    public void subtract(MutableObject<VoxelShape> owner, VoxelShape piece) {
        if (!piece.isEmpty()) this.holes.computeIfAbsent(owner, _ -> new ArrayList<>()).add(piece.getBoundingBox());
    }
}
