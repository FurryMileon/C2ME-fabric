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

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.common.random_instances.SimplifiedAtomicSimpleRandom;
import com.ishland.c2me.opts.worldgen.vanilla.mixin.carver.ChunkRandomAccess;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.ChunkRandom;
import net.minecraft.world.gen.carver.Carver;
import net.minecraft.world.gen.carver.CaveCarver;
import net.minecraft.world.gen.carver.RavineCarver;
import net.minecraft.world.gen.chunk.NoiseChunkGenerator;
import net.minecraft.world.gen.noise.NoiseConfig;

import java.util.concurrent.atomic.AtomicReferenceArray;

/** The same probability tests precede a source's carve for every target in its 17 by 17 neighbourhood. */
public final class CarverStarts {
    public static final boolean PLAIN = WorldgenMixins.unmodified(NoiseChunkGenerator.class, "generateCarvingMask")
            & WorldgenMixins.unmodified(NoiseConfig.class, "getSeed")
            & WorldgenMixins.unmodified(RegistryEntryList.Direct.class, "get", "size", "iterator", "getEntries")
            & WorldgenMixins.unmodified(RegistryEntry.Reference.class, "value")
            & WorldgenMixins.unmodified(ChunkRandom.class, "setCarverSeed", "setSeed", "nextLong", "nextFloat", "next")
            & WorldgenMixins.unmodified(SimplifiedAtomicSimpleRandom.class)
            & WorldgenMixins.unmodified(CaveCarver.class, "passesProbabilityCheck")
            & WorldgenMixins.unmodified(RavineCarver.class, "passesProbabilityCheck");

    // One immutable result, published only after all draws. Conflicts merely cause another trial.
    private record Trial(long seed, ChunkPos source, RegistryEntryList.Direct<Carver> list,
                         Carver[] rejected, long endState, int draws) {}

    private final AtomicReferenceArray<Trial> starts = new AtomicReferenceArray<>(128 * 64);

    public boolean skip(Iterable<RegistryEntry<Carver>> entries, ChunkPos source, long seed, ChunkRandom random) {
        if (!(entries instanceof RegistryEntryList.Direct<Carver> list) || random.getClass() != ChunkRandom.class) return false;
        ChunkRandomAccess counted = (ChunkRandomAccess) random;
        if (counted.c2me$baseRandom().getClass() != SimplifiedAtomicSimpleRandom.class) return false;
        var base = (SimplifiedAtomicSimpleRandom) counted.c2me$baseRandom();
        int index = (source.x() & 127) | ((source.z() & 63) << 7);
        Trial trial = this.starts.get(index);
        if (trial == null || trial.list != list || trial.seed != seed || !trial.source.equals(source)) {
            return this.test(index, source, seed, random, counted, base, list);
        }
        if (trial.rejected == null) return false;
        // Direct lists are immutable. The holders in them may have acquired a different value.
        for (int i = 0; i < trial.rejected.length; i++) {
            if (list.get(i).value() != trial.rejected[i]) return false;
        }
        base.setState(trial.endState);
        counted.c2me$setSampleCount(counted.c2me$sampleCount() + trial.draws);
        return true;
    }

    private boolean test(int index, ChunkPos source, long seed, ChunkRandom random, ChunkRandomAccess counted,
                         SimplifiedAtomicSimpleRandom base, RegistryEntryList.Direct<Carver> list) {
        if (list.size() == 0 || list.size() > 16) return false;
        Carver[] rejected = new Carver[list.size()];
        long state = base.state();
        int draws = counted.c2me$sampleCount();
        for (int i = 0; i < rejected.length; i++) {
            RegistryEntry<Carver> entry = list.get(i);
            if (entry.getClass() == RegistryEntry.Reference.class) {
                Carver carver = entry.value();
                if (carver instanceof CaveCarver || carver instanceof RavineCarver) {
                    random.setCarverSeed(seed + i, source.x(), source.z());
                    if (!carver.passesProbabilityCheck(random)) {
                        rejected[i] = carver;
                        continue;
                    }
                }
            }
            // A possibly successful or custom source goes through the entire original loop.
            base.setState(state);
            counted.c2me$setSampleCount(draws);
            this.starts.set(index, new Trial(seed, source, list, null, 0, 0));
            return false;
        }
        this.starts.set(index, new Trial(seed, source, list, rejected, base.state(), counted.c2me$sampleCount() - draws));
        return true;
    }
}
