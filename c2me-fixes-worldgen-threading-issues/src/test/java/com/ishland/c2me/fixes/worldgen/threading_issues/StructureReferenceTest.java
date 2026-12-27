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

package com.ishland.c2me.fixes.worldgen.threading_issues;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.structure.MineshaftGenerator;
import net.minecraft.structure.StructurePiecesList;
import net.minecraft.structure.StructureStart;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.CheckedRandom;
import net.minecraft.world.gen.structure.MineshaftStructure;
import net.minecraft.world.gen.structure.StructureKeys;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StructureReferenceTest {
    @Test
    void aPreviouslyLocatedStartStaysReferencedAcrossLoadAndRegeneration() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        var mineshaft = BuiltinRegistries.createWorldRegistries().getOrThrow(RegistryKeys.STRUCTURE)
                .getOrThrow(StructureKeys.MINESHAFT).value();
        var room = new MineshaftGenerator.MineshaftRoom(0, new CheckedRandom(42), 0, 0, MineshaftStructure.Type.NORMAL);
        var pieces = new StructurePiecesList(List.of(room));
        var loaded = new StructureStart(mineshaft, new ChunkPos(0, 0), 1, pieces);
        assertFalse(loaded.isNeverReferenced());
        var generated = new StructureStart(mineshaft, loaded.getPos(), 0, pieces);
        assertTrue(generated.isNeverReferenced());
        generated.setReferences(loaded.getReferences());
        assertFalse(generated.isNeverReferenced());
        generated.incrementReferences();
        assertEquals(2, generated.getReferences());
    }
}
