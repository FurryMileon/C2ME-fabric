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
import net.minecraft.util.math.MathHelper;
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
import net.minecraft.util.math.random.LocalRandom;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.gen.YOffset;
import net.minecraft.world.gen.carver.Carvable;
import net.minecraft.world.gen.carver.Carver;
import net.minecraft.world.gen.carver.CarvingMask;
import net.minecraft.world.gen.carver.CaveCarver;
import net.minecraft.world.gen.carver.RavineCarver;
import net.minecraft.world.gen.heightprovider.BiasedToBottomHeightProvider;
import net.minecraft.world.gen.heightprovider.ConstantHeightProvider;
import net.minecraft.world.gen.heightprovider.TrapezoidHeightProvider;
import net.minecraft.world.gen.heightprovider.UniformHeightProvider;
import net.minecraft.world.gen.heightprovider.VeryBiasedToBottomHeightProvider;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Follow each start once. Vanilla reseeds each tunnel independently and only uses the target chunk to
 * stop a branch or clip an ellipsoid. A survey records both operations, including where each branch
 * returns. Later chunks replay them with their own bounds, without walking the random path again.
 */
public final class CaveReach {
    private static final int RADIUS = 8;
    private static final int SIDE = RADIUS * 2 + 1;
    private static final int MAX_STARTS = 1024;
    private static final int MAX_REGIONS = 1024;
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
            CaveCarver.class, RavineCarver.class, RavineCarver.Shape.class,
            ChunkRandom.class, CheckedRandom.class, SimplifiedAtomicSimpleRandom.class)
            & WorldgenMixins.unmodified(Carver.class, "canCarveBranch", "carveRegion", "getBranchFactor")
            & WorldgenMixins.unmodified(Random.class, "createLocal")
            & WorldgenMixins.unmodified(LocalRandom.class, "nextFloat", "nextInt", "nextLong")
            & WorldgenMixins.unmodified(MathHelper.class, "sin", "cos", "floor", "nextBetween", "abs")
            & WorldgenMixins.unmodified(ChunkPos.class, "getOffsetX", "getOffsetZ", "getCenterX", "getCenterZ")
            & WorldgenMixins.unmodified(YOffset.class, YOffset.Context.class, CarvingMask.class)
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

    // Filled before publication. A failed test must jump past the whole subtree, not just one region.
    private static final class Tunnel {
        final Tunnel parent;
        int end;

        Tunnel(Tunnel parent) {
            this.parent = parent;
        }
    }

    private record Region(double x, double y, double z, double radius, double height, Carver.SkipPredicate skip,
                          Tunnel tunnel, int step, int length, float width) {}

    /** A private recording mask used only by the first visit to a start. */
    public static final class Survey implements Carvable {
        private final ChunkPos source;
        private final BitSet chunks = new BitSet(SIDE * SIDE);
        private final ArrayList<Region> regions = new ArrayList<>();
        private Tunnel tunnel;
        private int step;
        private int length;
        private float width;
        private boolean overflow;

        private Survey(ChunkPos source) {
            this.source = source;
        }

        public void enter() {
            this.tunnel = new Tunnel(this.tunnel);
        }

        public void leave() {
            this.tunnel.end = this.regions.size();
            this.tunnel = this.tunnel.parent;
        }

        public void branch(int step, int length, float width) {
            this.step = step;
            this.length = length;
            this.width = width;
        }

        public void note(double x, double y, double z, double radius, double height, Carver.SkipPredicate skip) {
            // Keep the reach bitmap even for unusually long starts. For those, only chunks actually
            // near the path should have to walk it again.
            if (this.regions.size() == MAX_REGIONS) {
                this.overflow = true;
                this.regions.clear();
                this.regions.trimToSize();
            }
            if (!this.overflow) {
                this.regions.add(new Region(x, y, z, radius, height, skip, this.tunnel, this.step, this.length, this.width));
            }
            // A region writes only columns within its horizontal radius, rounded outwards by a block or so.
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

        private void replay(ChunkPos target, Carvable mask) {
            for (int i = 0; i < this.regions.size();) {
                Region r = this.regions.get(i++);
                if (r.tunnel != null && !Carver.canCarveBranch(target, r.x, r.z, r.step, r.length, r.width)) {
                    i = r.tunnel.end;
                    continue;
                }
                Carver.carveRegion(target, r.x, r.y, r.z, r.radius, r.height, mask, r.skip);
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

    private record Result(Survey survey, long endSeed, int draws) {}

    // Emptied when full.
    private final ConcurrentHashMap<Start, Result> starts;

    public CaveReach(Carver carver) {
        boolean supported = VANILLA && switch (carver) {
            case CaveCarver c -> pure(c.y(), c.count(), c.thickness(), c.roomVerticalRadiusMultiplier(),
                    c.horizontalRadiusMultiplier(), c.verticalRadiusMultiplier(), c.startVerticalRadiusMultiplier(), c.floorLevel());
            case RavineCarver r -> pure(r.y(), r.verticalRotation(), r.shape().yScale(), r.shape().distanceFactor(),
                    r.shape().thickness(), r.shape().horizontalRadiusFactor());
            default -> false;
        };
        this.starts = supported ? new ConcurrentHashMap<>() : null;
    }

    private static boolean pure(Object... providers) {
        for (Object provider : providers) if (!PROVIDERS.contains(provider.getClass())) return false;
        return true;
    }

    /** Returns false without changing the mask or the random if vanilla still needs to run. */
    public boolean replay(YOffset.Context context, Random random, ChunkPos target, ChunkPos source,
                          Carvable mask, Operation<Boolean> carve) {
        int dx = target.x() - source.x(), dz = target.z() - source.z();
        if (this.starts == null || random.getClass() != ChunkRandom.class || mask.getClass() != CarvingMask.class
                || dx < -RADIUS || dx > RADIUS || dz < -RADIUS || dz > RADIUS) return false;
        ChunkRandomAccess counted = (ChunkRandomAccess) random;
        Random base = counted.c2me$baseRandom();
        long seed = seed(base);
        if (seed == UNKNOWN) return false;
        int chunk = (dx + RADIUS) * SIDE + dz + RADIUS;

        Start start = new Start(seed, source, context);
        Result result = this.starts.get(start);
        if (result == null) {
            int draws = counted.c2me$sampleCount();
            Survey survey = new Survey(source);
            carve.call(context, random, target, source, survey);
            result = new Result(survey, seed(base), counted.c2me$sampleCount() - draws);
            if (this.starts.size() >= MAX_STARTS) this.starts.clear();
            this.starts.put(start, result);
            if (survey.overflow && survey.chunks.get(chunk)) {
                setSeed(base, seed);
                counted.c2me$setSampleCount(draws);
                return false;
            }
        } else {
            if (result.survey.overflow && result.survey.chunks.get(chunk)) return false;
            setSeed(base, result.endSeed);
            counted.c2me$setSampleCount(counted.c2me$sampleCount() + result.draws);
        }
        if (result.survey.chunks.get(chunk)) result.survey.replay(target, mask);
        return true;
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
