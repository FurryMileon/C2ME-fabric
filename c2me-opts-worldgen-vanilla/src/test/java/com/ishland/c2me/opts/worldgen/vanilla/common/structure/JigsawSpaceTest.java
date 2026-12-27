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

import net.minecraft.util.function.BooleanBiFunction;
import net.minecraft.util.math.Box;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import org.apache.commons.lang3.mutable.MutableObject;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class JigsawSpaceTest {
    @Test
    void piecesTouchingParentsAndSiblingsFitJustAsTheyDoAfterVoxelSubtraction() {
        var random = new Random(328501);
        var space = new JigsawSpace();
        for (int x : new int[]{0, -29999800, 29999800}) {
            VoxelShape outer = VoxelShapes.cuboid(x - 10, -10, -10, x + 11, 10, 11);
            VoxelShape root = VoxelShapes.cuboid(x - 2, -2, -2, x + 2, 2, 2);
            VoxelShape available = VoxelShapes.combineAndSimplify(outer, root, BooleanBiFunction.ONLY_FIRST);
            var owner = new MutableObject<>(available);
            var other = new MutableObject<>(available);
            for (int i = 0; i < 96; i++) {
                int a = x + random.nextInt(-11, 11);
                int b = random.nextInt(-11, 11);
                int c = random.nextInt(-11, 11);
                var box = new Box(a, b, c, a + random.nextInt(1, 8), b + random.nextInt(1, 8), c + random.nextInt(1, 8));
                VoxelShape candidate = VoxelShapes.cuboid(box.contract(.25));
                boolean outside = VoxelShapes.matchesAnywhere(available, candidate, BooleanBiFunction.ONLY_SECOND);
                assertEquals(outside, space.intersects(owner, candidate)
                        || VoxelShapes.matchesAnywhere(owner.get(), candidate, BooleanBiFunction.ONLY_SECOND));
                assertFalse(space.intersects(other, candidate));
                if (!outside) {
                    VoxelShape piece = VoxelShapes.cuboid(box);
                    available = VoxelShapes.combine(available, piece, BooleanBiFunction.ONLY_FIRST);
                    space.subtract(owner, piece);
                }
            }
        }
    }
}
