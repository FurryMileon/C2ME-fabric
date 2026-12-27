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

package com.ishland.c2me.opts.worldgen.vanilla.common.carver;

import com.ishland.c2me.opts.worldgen.general.common.random_instances.SimplifiedAtomicSimpleRandom;
import com.ishland.c2me.opts.worldgen.vanilla.mixin.carver.ChunkRandomAccess;
import com.ishland.c2me.opts.worldgen.vanilla.mixin.terrain.CarvingMaskAccess;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.floatprovider.ConstantFloatProvider;
import net.minecraft.util.math.intprovider.ConstantIntProvider;
import net.minecraft.util.math.random.CheckedRandom;
import net.minecraft.util.math.random.ChunkRandom;
import net.minecraft.world.gen.YOffset;
import net.minecraft.world.gen.carver.Carver;
import net.minecraft.world.gen.carver.CarvingMask;
import net.minecraft.world.gen.carver.CaveCarver;
import net.minecraft.world.gen.carver.ConfiguredCarvers;
import net.minecraft.world.gen.carver.RavineCarver;
import net.minecraft.world.gen.heightprovider.ConstantHeightProvider;
import org.junit.jupiter.api.Test;

import java.util.BitSet;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CaveReachTest {
    @Test
    void aSplitCanStopBeforeEitherChildAndMustNotStopItsSibling() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        var one = new ConstantFloatProvider(1);
        var y = ConstantHeightProvider.create(YOffset.relativeToSeaLevel(-35));
        var wide = new ConstantFloatProvider(3.5f);
        var cave = new CaveCarver(1, y, ConstantIntProvider.create(3), wide, true, one,
                new ConstantFloatProvider(1.4f), one, one, new ConstantFloatProvider(-0.7f));
        var ravine = new RavineCarver(1, y, ConstantFloatProvider.ZERO,
                new RavineCarver.Shape(one, wide, 3, one, 1, 0, wide));
        for (Carver carver : new Carver[]{cave, ravine}) {
            for (int seed = 0; seed < 5; seed++) {
                var start = new ChunkPos(-14, seed - 2);
                var context = new YOffset.Context(-64, 384, 63);
                for (int x = -8; x <= 8; x++) {
                    for (int z = -8; z <= 8; z++) {
                        var target = new ChunkPos(start.x() + x, start.z() + z);
                        // Subclasses use the original method, not its shortcut.
                        var original = new ChunkRandom(new CheckedRandom(seed)) {};
                        var actual = new ChunkRandom(new SimplifiedAtomicSimpleRandom(seed));
                        assertEquals(carve(carver, start, target, context, original),
                                carve(carver, start, target, context, actual), target::toString);
                        assertEquals(((ChunkRandomAccess) original).c2me$sampleCount(),
                                ((ChunkRandomAccess) actual).c2me$sampleCount());
                        assertEquals(original.nextLong(), actual.nextLong());
                    }
                }
            }
        }
    }

    @Test
    void cachedRejectionsAdvanceTheRandomAndNeverAliasAnotherStart() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        var registry = BuiltinRegistries.createWorldRegistries().getOrThrow(RegistryKeys.CARVER_WORLDGEN);
        var carvers = RegistryEntryList.of(registry.getOrThrow(ConfiguredCarvers.CAVE),
                registry.getOrThrow(ConfiguredCarvers.CAVE_EXTRA_UNDERGROUND), registry.getOrThrow(ConfiguredCarvers.CANYON));
        var starts = new CarverStarts();
        for (int x = -24; x < 24; x++) {
            for (long seed : new long[]{1234, Long.MAX_VALUE}) {
                for (int shift : new int[]{0, 0, 128, 128, 0}) {
                    var source = new ChunkPos(x + shift, -2);
                    var expected = new ChunkRandom(new CheckedRandom(shift));
                    var actual = new ChunkRandom(new SimplifiedAtomicSimpleRandom(shift));
                    expected.nextLong();
                    actual.nextLong();
                    boolean empty = true;
                    for (int i = 0; i < carvers.size(); i++) {
                        expected.setCarverSeed(seed + i, source.x(), source.z());
                        if (carvers.get(i).value().passesProbabilityCheck(expected)) {
                            empty = false;
                            expected = new ChunkRandom(new CheckedRandom(shift));
                            expected.nextLong();
                            break;
                        }
                    }
                    assertEquals(empty, starts.skip(carvers, source, seed, actual));
                    assertEquals(expected.getSampleCount(), actual.getSampleCount());
                    assertEquals(expected.nextLong(), actual.nextLong());
                }
            }
        }
    }

    private static BitSet carve(Carver carver, ChunkPos start, ChunkPos target, YOffset.Context context, ChunkRandom random) {
        var mask = new CarvingMask(-63, 312);
        carver.carve(context, random, target, start, mask);
        return ((CarvingMaskAccess) mask).c2me$bits();
    }
}
