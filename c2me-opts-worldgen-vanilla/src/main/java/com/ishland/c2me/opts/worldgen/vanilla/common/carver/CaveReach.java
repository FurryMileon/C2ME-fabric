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
import com.ishland.c2me.opts.worldgen.vanilla.mixin.carver.CarverRandomAccess;
import com.ishland.c2me.opts.worldgen.vanilla.mixin.carver.ChunkRandomAccess;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.floatprovider.ConstantFloatProvider;
import net.minecraft.util.math.floatprovider.TrapezoidFloatProvider;
import net.minecraft.util.math.floatprovider.UniformFloatProvider;
import net.minecraft.util.math.intprovider.BiasedToBottomIntProvider;
import net.minecraft.util.math.intprovider.ConstantIntProvider;
import net.minecraft.util.math.intprovider.TrapezoidIntProvider;
import net.minecraft.util.math.intprovider.UniformIntProvider;
import net.minecraft.util.math.intprovider.VeryBiasedToBottomIntProvider;
import net.minecraft.util.math.random.CheckedRandom;
import net.minecraft.util.math.random.ChunkRandom;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.gen.YOffset;
import net.minecraft.world.gen.carver.Carvable;
import net.minecraft.world.gen.carver.Carver;
import net.minecraft.world.gen.carver.CaveCarver;
import net.minecraft.world.gen.heightprovider.BiasedToBottomHeightProvider;
import net.minecraft.world.gen.heightprovider.ConstantHeightProvider;
import net.minecraft.world.gen.heightprovider.TrapezoidHeightProvider;
import net.minecraft.world.gen.heightprovider.UniformHeightProvider;
import net.minecraft.world.gen.heightprovider.VeryBiasedToBottomHeightProvider;

import java.util.BitSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which chunks each cave start of one carver writes into. A chunk runs the carver for every start within
 * eight chunks of it, and few of those come near. The first chunk to see a start runs vanilla's carving
 * against a {@link Survey}; a chunk outside the noted ones then only takes over the random's final state.
 */
public final class CaveReach {
    private static final int RADIUS = 8;
    private static final int SIDE = RADIUS * 2 + 1;
    private static final int MAX_STARTS = 8192;
    private static final long UNKNOWN = -1L;
    // Providers that are pure functions of the random and the height context. The normal
    // distributions are not: they keep a spare gaussian outside the seed.
    private static final Set<Class<?>> PROVIDERS = Set.of(
            ConstantIntProvider.class,
            UniformIntProvider.class,
            BiasedToBottomIntProvider.class,
            VeryBiasedToBottomIntProvider.class,
            TrapezoidIntProvider.class,
            ConstantFloatProvider.class,
            UniformFloatProvider.class,
            TrapezoidFloatProvider.class,
            ConstantHeightProvider.class,
            UniformHeightProvider.class,
            BiasedToBottomHeightProvider.class,
            VeryBiasedToBottomHeightProvider.class,
            TrapezoidHeightProvider.class);
    private static final boolean VANILLA = WorldgenMixins.unmodifiedExcept(
            name -> name.startsWith("com.ishland.c2me.opts.worldgen.vanilla.mixin.carver."),
            CaveCarver.class, ChunkRandom.class, CheckedRandom.class, SimplifiedAtomicSimpleRandom.class)
            // Skipped for chunks a start does not reach: the providers, the carving helpers and the random's own.
            & WorldgenMixins.unmodified(Carver.class, "canCarveBranch", "carveRegion")
            & WorldgenMixins.unmodified(ChunkRandom.class, "nextInt", "nextFloat", "nextLong")
            & WorldgenMixins.unmodified(ConstantIntProvider.class, "get")
            & WorldgenMixins.unmodified(UniformIntProvider.class, "get")
            & WorldgenMixins.unmodified(BiasedToBottomIntProvider.class, "get")
            & WorldgenMixins.unmodified(VeryBiasedToBottomIntProvider.class, "get")
            & WorldgenMixins.unmodified(TrapezoidIntProvider.class, "get")
            & WorldgenMixins.unmodified(ConstantFloatProvider.class, "get")
            & WorldgenMixins.unmodified(UniformFloatProvider.class, "get")
            & WorldgenMixins.unmodified(TrapezoidFloatProvider.class, "get")
            & WorldgenMixins.unmodified(ConstantHeightProvider.class, "get")
            & WorldgenMixins.unmodified(UniformHeightProvider.class, "get")
            & WorldgenMixins.unmodified(BiasedToBottomHeightProvider.class, "get")
            & WorldgenMixins.unmodified(VeryBiasedToBottomHeightProvider.class, "get")
            & WorldgenMixins.unmodified(TrapezoidHeightProvider.class, "get");

    /** A carving mask which only notes which chunks around the start a carved region can write into. */
    public static final class Survey implements Carvable {
        private final ChunkPos source;
        private final BitSet chunks = new BitSet(SIDE * SIDE);

        private Survey(ChunkPos source) {
            this.source = source;
        }

        /** A region writes only columns within its horizontal radius, rounded outwards by a block or so. */
        public void note(double x, double z, double radius) {
            double reach = Math.abs(radius);
            int fromX = Math.max((int) Math.floor((x - reach - 2) / 16) - this.source.x(), -RADIUS);
            int toX = Math.min((int) Math.floor((x + reach) / 16) - this.source.x(), RADIUS);
            int fromZ = Math.max((int) Math.floor((z - reach - 2) / 16) - this.source.z(), -RADIUS);
            int toZ = Math.min((int) Math.floor((z + reach) / 16) - this.source.z(), RADIUS);
            if (fromZ > toZ) return;
            for (int dx = fromX; dx <= toX; dx++) {
                int row = (dx + RADIUS) * SIDE + RADIUS;
                this.chunks.set(row + fromZ, row + toZ + 1);
            }
        }

        @Override
        public void set(int offsetX, int y, int offsetZ) {
            throw new IllegalStateException("A survey is not carved");
        }

        @Override
        public int getBottomY() {
            throw new IllegalStateException("A survey is not carved");
        }

        @Override
        public int getTopY() {
            throw new IllegalStateException("A survey is not carved");
        }
    }

    // Everything vanilla's carving depends on, apart from the chunk being carved and the carver itself.
    private record Start(long seed, ChunkPos source, YOffset.Context context) {}

    private record Result(BitSet chunks, long endSeed, int draws) {}

    // Emptied when full.
    private final ConcurrentHashMap<Start, Result> starts;

    public CaveReach(CaveCarver carver) {
        boolean supported = VANILLA;
        for (Object provider : new Object[] {carver.y(), carver.count(), carver.thickness(),
                carver.roomVerticalRadiusMultiplier(), carver.horizontalRadiusMultiplier(),
                carver.verticalRadiusMultiplier(), carver.startVerticalRadiusMultiplier(), carver.floorLevel()}) {
            supported &= PROVIDERS.contains(provider.getClass());
        }
        this.starts = supported ? new ConcurrentHashMap<>() : null;
    }

    /**
     * Whether the start at {@code source} has to be carved for {@code target}. If not, the random is left as
     * carving would leave it; otherwise it is untouched.
     */
    public boolean reaches(YOffset.Context context, Random random, ChunkPos target, ChunkPos source,
                           Operation<Boolean> carve) {
        int dx = target.x() - source.x(), dz = target.z() - source.z();
        if (this.starts == null || random.getClass() != ChunkRandom.class
                || Math.abs(dx) > RADIUS || Math.abs(dz) > RADIUS) return true;
        ChunkRandomAccess counted = (ChunkRandomAccess) random;
        Random base = counted.c2me$baseRandom();
        long seed = seed(base);
        if (seed == UNKNOWN) return true;
        int chunk = (dx + RADIUS) * SIDE + dz + RADIUS;

        Start start = new Start(seed, source, context);
        Result result = this.starts.get(start);
        if (result == null) {
            int draws = counted.c2me$sampleCount();
            Survey survey = new Survey(source);
            carve.call(context, random, target, source, survey);
            result = new Result(survey.chunks, seed(base), counted.c2me$sampleCount() - draws);
            if (this.starts.size() >= MAX_STARTS) this.starts.clear();
            this.starts.put(start, result);
            // Back to where the survey began.
            setSeed(base, seed);
            counted.c2me$setSampleCount(draws);
        }
        if (result.chunks.get(chunk)) return true;
        setSeed(base, result.endSeed);
        counted.c2me$setSampleCount(counted.c2me$sampleCount() + result.draws);
        return false;
    }

    // The 48-bit seed determines every later draw of these two generators.
    private static long seed(Random base) {
        if (base.getClass() == SimplifiedAtomicSimpleRandom.class) return ((SimplifiedAtomicSimpleRandom) base).state();
        if (base.getClass() == CheckedRandom.class) return ((CarverRandomAccess) base).c2me$seed().get();
        return UNKNOWN;
    }

    private static void setSeed(Random base, long seed) {
        if (base instanceof SimplifiedAtomicSimpleRandom simple) {
            simple.setState(seed);
        } else {
            ((CarverRandomAccess) base).c2me$seed().set(seed);
        }
    }
}
