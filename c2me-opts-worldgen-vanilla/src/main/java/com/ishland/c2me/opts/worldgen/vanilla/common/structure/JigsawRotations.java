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
import net.minecraft.block.BlockState;
import net.minecraft.block.JigsawBlock;
import net.minecraft.block.enums.Orientation;
import net.minecraft.structure.StructurePlacementData;
import net.minecraft.structure.StructureTemplate;
import net.minecraft.structure.StructureTemplate.JigsawBlockInfo;
import net.minecraft.util.math.BlockMirror;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.BlockRotation;
import net.minecraft.util.math.DirectionTransformation;
import net.minecraft.util.math.Vec3i;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;

/** The pool tries each candidate at the origin, often in all four orientations. Keep its rotated
 * connectors in template order, never the shuffled list used for a particular attachment attempt. */
public final class JigsawRotations {
    public static final boolean PLAIN = WorldgenMixins.unmodified(StructureTemplate.class,
            "getJigsawInfos", "transform", "transformAround")
            & WorldgenMixins.unmodified(StructurePlacementData.class, "getMirror", "getRotation", "getPosition")
            & WorldgenMixins.unmodified(StructureTemplate.PalettedBlockInfoList.class, "getOrCreateJigsawBlockInfos")
            & WorldgenMixins.unmodifiedIncludingAdditions(JigsawBlockInfo.class)
            & WorldgenMixins.unmodified(BlockState.class, "rotate", "getBlock", "with", "get")
            & WorldgenMixins.unmodified(JigsawBlock.class, "rotate")
            & WorldgenMixins.unmodified(BlockPos.class, Vec3i.class, BlockRotation.class, DirectionTransformation.class,
            Orientation.class);

    private record Entry(List<JigsawBlockInfo> source, ArrayList<JigsawBlockInfo> rotated) {}

    private final AtomicReferenceArray<Entry> entries = new AtomicReferenceArray<>(BlockRotation.values().length);

    public List<JigsawBlockInfo> atOrigin(StructurePlacementData placement, List<JigsawBlockInfo> source) {
        if (placement.getPosition() != BlockPos.ORIGIN || placement.getMirror() != BlockMirror.NONE) return null;
        BlockRotation rotation = placement.getRotation();
        Entry entry = this.entries.get(rotation.ordinal());
        // PalettedBlockInfoList memoizes an immutable list. Reloading a template or selecting a
        // different palette changes its identity, so a stale hit cannot supply the new connectors.
        if (entry == null || entry.source != source) {
            for (JigsawBlockInfo info : source) {
                if (info.pos().getClass() != BlockPos.class || info.state().getClass() != BlockState.class
                        || info.state().getBlock().getClass() != JigsawBlock.class) return null;
            }
            ArrayList<JigsawBlockInfo> rotated = new ArrayList<>(source.size());
            for (JigsawBlockInfo info : source) {
                rotated.add(info.withInfo(StructureTemplate.transform(placement, info.pos()).add(BlockPos.ORIGIN),
                        info.state().rotate(rotation)));
            }
            this.entries.set(rotation.ordinal(), entry = new Entry(source, rotated));
        }
        return new ArrayList<>(entry.rotated);
    }
}
