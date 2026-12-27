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

package com.ishland.c2me.base.common.util;

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Eligibility check for paths that replace several vanilla calls with a single read.
 * <p>
 * What mixins did is taken from {@link MixinObserver}; other bytecode transformers and foreign writes to fields
 * are not noticed.
 * <p>
 * A path names the classes it takes over from and, where it does not take over the whole class, the methods
 * whose behaviour it replaces or skips. Methods are written with the names of the sources; the build translates
 * them and fails on a name the class does not have, so they have to be literals at the call. Calls between
 * vanilla methods are not followed: a change to a helper only counts if the helper is named.
 */
public final class WorldgenMixins {
    private static final String EVERYTHING = "*";
    private static final Logger LOGGER = LoggerFactory.getLogger("C2ME Worldgen");
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();
    private static final String NAMES = "c2me-worldgen-names.tsv";

    // Mixin name -> the names of the methods that run its code, and of those whose own body it changes.
    private record Changes(Map<String, Set<String>> methods, Map<String, Set<String>> bodies) {}

    private static final ClassValue<Changes> CHANGES = new ClassValue<>() {
        @Override
        protected Changes computeValue(Class<?> type) {
            return changes(type);
        }
    };

    private WorldgenMixins() {}

    /** Whether no other mod changes what any method of these classes does. */
    public static boolean unmodified(Class<?>... types) {
        return unmodifiedExcept(WorldgenMixins::allowed, types);
    }

    /**
     * For shortcuts that change private storage. A foreign accessor or helper can observe it even
     * when no original method calls that helper, so the normal behaviour check alone is not enough.
     */
    public static boolean unmodifiedIncludingAdditions(Class<?> type) {
        if (!unmodified(type)) return false;
        for (Method method : type.getDeclaredMethods()) {
            MixinMerged origin = method.getDeclaredAnnotation(MixinMerged.class);
            if (origin != null && !allowed(origin.mixin())) return false;
        }
        return true;
    }

    /**
     * A field can also escape through an access widener, without any new method. Check by type
     * rather than source name, which is not necessarily the field's name in production.
     */
    public static boolean privateStorage(Class<?> owner, Class<?> fieldType) {
        if (!unmodifiedIncludingAdditions(owner)) return false;
        try {
            for (var field : owner.getDeclaredFields()) {
                if (field.getType() == fieldType && !Modifier.isPrivate(field.getModifiers())) return false;
            }
            return true;
        } catch (LinkageError | SecurityException unavailable) {
            // An optional mod may contribute a field whose type is not available.
            return false;
        }
    }

    /** The same, trusting exactly the mixins that {@code trusted} accepts. */
    public static boolean unmodifiedExcept(Predicate<String> trusted, Class<?>... types) {
        for (Class<?> type : types) {
            if (!check(type, trusted, null, false)) return false;
        }
        return true;
    }

    /**
     * Whether no other mod changes what these methods do when called on the class: its own declarations,
     * including overrides a mod adds, and those it inherits.
     */
    public static boolean unmodified(Class<?> type, String method, String... methods) {
        return check(type, WorldgenMixins::allowed, false, method, methods);
    }

    /** For a shortcut that preserves a particular mixin's behaviour on just these methods. */
    public static boolean unmodifiedExcept(Predicate<String> compatible, Class<?> type, String method, String... methods) {
        return check(type, name -> allowed(name) || compatible.test(name), false, method, methods);
    }

    /**
     * Like {@link #unmodified(Class, String, String...)}, but mods may run code around the methods as long as
     * their bodies are the original ones: for a path that replaces the body and keeps calling the method.
     */
    public static boolean onlyWrapped(Class<?> type, String method, String... methods) {
        return check(type, WorldgenMixins::allowed, true, method, methods);
    }

    private static boolean check(Class<?> type, Predicate<String> trusted, boolean bodies, String method, String[] methods) {
        final Set<String> names = new HashSet<>();
        if (!runtimeNames(type, method, names)) return false;
        for (String other : methods) {
            if (!runtimeNames(type, other, names)) return false;
        }
        final List<Class<?>> pending = new ArrayList<>();
        final Set<Class<?>> seen = new HashSet<>();
        pending.add(type);
        boolean unmodified = true;
        while (!pending.isEmpty()) {
            final Class<?> next = pending.removeLast();
            if (next == null || next == Object.class || !seen.add(next)) continue;
            unmodified &= check(next, trusted, names, bodies);
            // Initialisers are only named for what the class itself sets up.
            names.removeIf(name -> name.startsWith("<"));
            pending.add(next.getSuperclass());
            Collections.addAll(pending, next.getInterfaces());
        }
        return unmodified;
    }

    private static boolean check(Class<?> type, Predicate<String> trusted, Set<String> names, boolean bodies) {
        boolean unmodified = true;
        final Changes changes = CHANGES.get(type);
        for (var entry : (bodies ? changes.bodies() : changes.methods()).entrySet()) {
            final String mixin = entry.getKey();
            // A method-specific exception needs evidence about the target, not a class
            // transformed before the observer was installed.
            if (trusted.test(mixin) && (names == null || !entry.getValue().contains(EVERYTHING) || allowed(mixin))) continue;
            final Set<String> changed = new TreeSet<>(entry.getValue());
            if (names != null && !changed.contains(EVERYTHING)) changed.retainAll(names);
            changed.removeAll(harmless(mixin));
            if (changed.isEmpty()) continue;
            unmodified = false;
            if (REPORTED.add(type.getName() + ' ' + mixin)) {
                LOGGER.info("Using vanilla code where {} is involved, {} changed by {}", type.getName(),
                        changed.contains(EVERYTHING) ? "it may be" : String.join(", ", changed) + " is", mixin);
            }
        }
        return unmodified;
    }

    // What was observed while the mixins were applied, plus what only the finished class shows: methods added
    // over inherited ones.
    private static Changes changes(Class<?> type) {
        try {
            final MixinObserver.Observed observed = MixinObserver.get(type);
            final Map<String, Set<String>> changes = new HashMap<>();
            final Map<String, Set<String>> bodies = new HashMap<>();
            if (observed != null) {
                observed.changed().forEach((mixin, names) -> changes.put(mixin, new TreeSet<>(names)));
                observed.inside().forEach((mixin, names) -> bodies.put(mixin, new TreeSet<>(names)));
            }
            final Set<Class<?>> original = observed == null ? Set.of() : originalSupertypes(type, observed);
            for (Method method : type.getDeclaredMethods()) {
                final MixinMerged origin = method.getDeclaredAnnotation(MixinMerged.class);
                if (origin == null) continue;
                if (observed == null) {
                    // Applied before anyone was looking.
                    changes.put(origin.mixin(), Set.of(EVERYTHING));
                    bodies.put(origin.mixin(), Set.of(EVERYTHING));
                } else if (!observed.replaced().contains(key(method)) && declares(original, method)) {
                    changes.computeIfAbsent(origin.mixin(), _ -> new TreeSet<>()).add(method.getName());
                    bodies.computeIfAbsent(origin.mixin(), _ -> new TreeSet<>()).add(method.getName());
                }
            }
            if (observed != null) addedDefaults(type, observed, original, changes, bodies);
            return new Changes(changes, bodies);
        } catch (LinkageError | TypeNotPresentException unavailable) {
            // A signature may refer to a class of an optional mod.
            final Map<String, Set<String>> everything = Map.of(type.getName(), Set.of(EVERYTHING));
            return new Changes(everything, everything);
        }
    }

    // Defaults of interfaces a mixin added, or of their parents, can take the place of inherited ones.
    private static void addedDefaults(Class<?> type, MixinObserver.Observed observed, Set<Class<?>> original,
                                      Map<String, Set<String>> changes, Map<String, Set<String>> bodies) {
        final List<Class<?>> pending = new ArrayList<>();
        Collections.addAll(pending, type.getInterfaces());
        for (int i = 0; i < pending.size(); i++) {
            final Class<?> added = pending.get(i);
            if (original.contains(added) || observed.interfaces().contains(added.getName())) continue;
            for (Method method : added.getDeclaredMethods()) {
                if (method.isDefault() && declares(original, method)) {
                    changes.computeIfAbsent(added.getName(), _ -> new TreeSet<>()).add(method.getName());
                    bodies.computeIfAbsent(added.getName(), _ -> new TreeSet<>()).add(method.getName());
                }
            }
            Collections.addAll(pending, added.getInterfaces());
        }
    }

    private static String key(Method method) {
        return method.getName()
                + MethodType.methodType(method.getReturnType(), method.getParameterTypes()).descriptorString();
    }

    // Everything the class was before any mixin added to it.
    private static Set<Class<?>> originalSupertypes(Class<?> type, MixinObserver.Observed observed) {
        final Set<Class<?>> result = new HashSet<>();
        final List<Class<?>> pending = new ArrayList<>();
        pending.add(type);
        while (!pending.isEmpty()) {
            final Class<?> next = pending.removeLast();
            final MixinObserver.Observed seen = next == type ? observed : MixinObserver.get(next);
            if (next.getSuperclass() != null && result.add(next.getSuperclass())) pending.add(next.getSuperclass());
            for (Class<?> parent : next.getInterfaces()) {
                if ((seen == null || seen.interfaces().contains(parent.getName())) && result.add(parent)) {
                    pending.add(parent);
                }
            }
        }
        return result;
    }

    // Whether one of these had a method with this signature to inherit before any mixin added one.
    private static boolean declares(Set<Class<?>> supertypes, Method method) {
        if (Modifier.isStatic(method.getModifiers()) || Modifier.isPrivate(method.getModifiers())) return false;
        for (Class<?> parent : supertypes) {
            final MixinObserver.Observed above = MixinObserver.get(parent);
            for (Method inherited : parent.getDeclaredMethods()) {
                if (inherited.getName().equals(method.getName())
                        && Arrays.equals(inherited.getParameterTypes(), method.getParameterTypes())
                        && !Modifier.isStatic(inherited.getModifiers()) && !Modifier.isPrivate(inherited.getModifiers())
                        && (!inherited.isAnnotationPresent(MixinMerged.class)
                        || above == null || above.replaced().contains(key(inherited)))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean runtimeNames(Class<?> type, String name, Set<String> into) {
        // The sources' own names are the runtime names in development, and for C2ME's classes.
        if (name.startsWith("<") || Names.IDENTITY || !(type.getName().startsWith("net.minecraft.") || type.getName().startsWith("com.mojang."))) {
            into.add(name);
            return true;
        }
        final List<String> names = Names.TABLE.get(type.getName() + ' ' + name);
        if (names == null) {
            LOGGER.error("No runtime name for {}.{}, using vanilla code", type.getName(), name);
            return false;
        }
        into.addAll(names);
        return true;
    }

    private static final class Names {
        static final boolean IDENTITY = FabricLoader.getInstance().getMappingResolver()
                .getCurrentRuntimeNamespace().equals("named");
        static final Map<String, List<String>> TABLE = IDENTITY ? Map.of() : load();

        // Lines of "class <tab> name in the sources <tab> runtime names", one file for each module that has paths.
        private static Map<String, List<String>> load() {
            final Map<String, List<String>> table = new HashMap<>();
            try {
                for (URL url : Collections.list(WorldgenMixins.class.getClassLoader().getResources(NAMES))) {
                    try (var reader = new BufferedReader(new InputStreamReader(url.openStream(), StandardCharsets.UTF_8))) {
                        reader.lines().forEach(line -> {
                            final String[] parts = line.split("\t");
                            table.put(parts[0] + ' ' + parts[1], List.of(parts[2].split(",")));
                        });
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return table;
        }
    }

    /** Methods a foreign mixin changes without changing their results. */
    private static Set<String> harmless(String mixin) {
        return switch (mixin) {
            // No-op thread checks. Packing still takes the pair and generation owns its
            // sections. This does not give the compact lock permission to share a detector:
            // unmodifiedIncludingAdditions checks the foreign methods themselves as well.
            case "com.ishland.vmp.mixins.general.no_locking.MixinPalettedContainer",
                 "net.caffeinemc.mods.lithium.mixin.chunk.no_locking.PalettedContainerMixin" ->
                    Set.of("acquire", "release", "lock", "unlock");
            // The four-argument setter delegates to the unlocked setter, as generation does.
            case "net.caffeinemc.mods.lithium.mixin.chunk.no_locking.LevelChunkSectionMixin" -> Set.of("setBlockState");
            // Generation works with valid indices and values. Neither storage layout changes.
            case "net.caffeinemc.mods.lithium.mixin.chunk.no_validation.SimpleBitStorageMixin",
                 "net.caffeinemc.mods.lithium.mixin.chunk.no_validation.ZeroBitStorageMixin" ->
                    Set.of("get", "set", "getAndSet", "swap");
            // Only the palette factory changes. Raw reads/writes check the installed
            // palette and storage, not a presumed palette type for a given bit width.
            case "net.caffeinemc.mods.lithium.mixin.chunk.palette.StrategyMixin$Strategy1Mixin",
                 "net.caffeinemc.mods.lithium.mixin.chunk.palette.StrategyMixin$Strategy2Mixin" ->
                    Set.of("getConfigurationForBitCount", "createType");
            // Same integer coordinates, axis permutations and dimension bounds.
            case "net.caffeinemc.mods.lithium.mixin.math.fast_blockpos.BlockPosMixin" ->
                    Set.of("above", "below", "north", "east", "south", "west", "up", "down");
            // The enum caches the three components of its constructor vector. The
            // opposite lookup and the single bounded random draw use the same values.
            case "net.caffeinemc.mods.lithium.mixin.math.fast_blockpos.DirectionMixin" ->
                    Set.of("<init>", "getStepX", "getStepY", "getStepZ", "getOffsetX", "getOffsetY", "getOffsetZ");
            case "net.caffeinemc.mods.lithium.mixin.math.fast_util.DirectionMixin" ->
                    Set.of("getOpposite", "getRandom", "random");
            case "net.caffeinemc.mods.lithium.mixin.math.fast_util.AxisCycleDirectionMixin$ForwardMixin",
                 "net.caffeinemc.mods.lithium.mixin.math.fast_util.AxisCycleDirectionMixin$BackwardMixin" -> Set.of("cycle");
            case "net.caffeinemc.mods.lithium.mixin.world.inline_height.LevelMixin" ->
                    Set.of("getHeight", "getMinY", "getMaxY", "isOutsideBuildHeight",
                            "getBottomY", "getTopYInclusive", "isOutOfHeightLimit");
            // Lithium checks its compact table against every vanilla entry at startup.
            case "net.caffeinemc.mods.lithium.mixin.math.sine_lut.MthMixin" -> Set.of("sin", "cos");
            // Constant fluid property cached at construction; temperature computed without the position cache.
            case "net.caffeinemc.mods.lithium.mixin.block.flatten_states.FluidStateMixin" -> Set.of("isEmpty");
            case "net.caffeinemc.mods.lithium.mixin.world.temperature_cache.BiomeMixin" -> Set.of("getTemperature");
            // Compound entries still copy by value. PackedTicks observes the backing map's key order.
            case "net.caffeinemc.mods.lithium.mixin.alloc.nbt.CompoundTagMixin" -> Set.of("<init>", "copy", "shallowCopy");
            // FerriteCore's property transitions use a shared table and its size accessors read the same fields.
            case "malte0811.ferritecore.mixin.fastmap.FastMapStateHolderMixin" -> Set.of("setValueInternal");
            case "malte0811.ferritecore.mixin.accessors.DiscreteVSAccess" -> Set.of("getXSize", "getYSize", "getZSize");
            // Both turn the mod's own changes of leaves off while vanilla's code runs.
            case "snownee.passablefoliage.mixin.MultifaceBlockMixin" -> Set.of("canAttachTo");
            case "snownee.passablefoliage.mixin.BlockStateMixin" -> Set.of("getBlockSupportShape");
            default -> Set.of();
        };
    }

    private static boolean allowed(String name) {
        return switch (name) {
            // Computes the temperature instead of caching it, as MixinBiomeTemperature does.
            case "org.embeddedt.modernfix.common.mixin.perf.remove_biome_temperature_cache.BiomeMixin",
                 // Only drops the warning about reads outside the write zone, which the fast reads never make.
                 "com.telepathicgrunt.repurposedstructures.mixins.level.WorldGenRegionMixin",
                 // Counts the three vanilla airs instead of isAir(); terrain spans leave what the two
                 // disagree about to ChunkSection.setBlockState.
                 "net.fabricmc.fabric.mixin.block.LevelChunkSectionMixin",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.column.MixinColumnReuse",
                 "com.ishland.c2me.opts.allocs.mixin.object_pooling_caching.MixinChunkGenerator",
                 "com.ishland.c2me.opts.allocs.mixin.object_pooling_caching.StructureStartsAccess",
                 "com.ishland.c2me.opts.allocs.mixin.object_pooling_caching.MixinChunkNoiseSampler",
                 "com.ishland.c2me.opts.worldgen.general.mixin.fluid.MixinDryWrite",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.structure_weight_sampler.MixinBeardifier",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.structure_weight_sampler.BeardContributions",
                 "com.ishland.c2me.base.mixin.access.IStructureWeightSampler",
                 "com.ishland.c2me.opts.worldgen.general.mixin.fluid.MixinDryColumn",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.surface.MixinChunkTerrainBuilder",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.terrain.CarvingMaskAccess",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.carver.MixinNoiseChunkGenerator",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.terrain.MixinChunkSection",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.terrain.MixinSurfaceSampler",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.column.ColumnStates",
                 "com.ishland.c2me.opts.allocs.mixin.object_pooling_caching.MixinMaterialRuleContext",
                 "com.ishland.c2me.opts.worldgen.general.mixin.density.MixinUpscaleSampler",
                 "com.ishland.c2me.opts.worldgen.general.mixin.density.MixinRangeChoiceSampler",
                 "com.ishland.c2me.opts.worldgen.general.mixin.columns.MixinColumnRange",
                 "com.ishland.c2me.opts.worldgen.general.mixin.ridges.MixinRangeChoice",
                 "com.ishland.c2me.opts.worldgen.general.mixin.ridges.MixinTerrainMinimum",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.crown.BitSetShapeAccess",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.crown.MixinTreeDecoratorGenerator",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.crown.MixinTreeFeature",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.crown.MixinStructureTemplate",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.disk.MixinDiskFeature",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.geode.MixinGeodeFeature",
                 "com.ishland.c2me.opts.worldgen.general.mixin.random_instances.MixinRedirectAtomicSimpleRandom",
                 "com.ishland.c2me.opts.worldgen.general.mixin.fiddle.MixinCachedChunkBiomeResolver",
                 "com.ishland.c2me.opts.worldgen.general.mixin.fiddle.ChunkBiomeSupplierAccess",
                 "com.ishland.c2me.opts.worldgen.general.mixin.fiddle.MixinChunkGenerating",
                 "net.fabricmc.fabric.mixin.event.lifecycle.ChunkStatusTasksMixin",
                 "com.ishland.c2me.opts.natives_math.mixin.MixinGenerationBiomeView",
                 "com.ishland.c2me.threading.lighting.mixin.vanilla_engine.MixinChunkLightSources",
                 "com.ishland.c2me.threading.lighting.mixin.vanilla_engine.MixinChunkSkyLight",
                 "com.ishland.c2me.opts.worldgen.general.mixin.region.MixinHeightmap",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.ore.MixinHeightmapPeak",
                 "com.ishland.c2me.opts.worldgen.general.mixin.shape.MixinBitSetVoxelSet",
                 "com.ishland.c2me.base.mixin.access.IWorldChunk",
                 "com.ishland.c2me.notickvd.mixin.MixinWorldChunk",
                 "com.ishland.c2me.rewrites.chunksystem.mixin.MixinWorldChunk",
                 "com.ishland.c2me.rewrites.chunksystem.mixin.fluid_postprocessing.MixinWorldChunk",
                 "net.fabricmc.fabric.mixin.event.lifecycle.server.LevelChunkMixin",
                 "com.ishland.c2me.threading.lighting.mixin.vanilla_engine.MixinChunkLightProvider",
                 "com.ishland.c2me.threading.lighting.mixin.vanilla_engine.MixinChunkSkyLightProvider",
                 "com.ishland.c2me.threading.lighting.mixin.vanilla_engine.MixinDeferBlockLight",
                 "com.ishland.c2me.threading.lighting.mixin.vanilla_engine.MixinLightStorage",
                 "com.ishland.c2me.threading.lighting.mixin.vanilla_engine.MixinPalettedContainer",
                 "com.ishland.c2me.threading.lighting.mixin.vanilla_engine.MixinSubmitOwnLight",
                 "com.ishland.c2me.threading.lighting.mixin.vanilla_engine.MixinSplitServerLighting",
                 "com.ishland.c2me.rewrites.chunksystem.mixin.fixes.MixinLightStorage",
                 "com.ishland.c2me.fixes.worldgen.threading_issues.mixin.threading.MixinLightStorage",
                 "com.ishland.c2me.opts.math.mixin.blend.MixinBlendLimits",
                 "com.ishland.c2me.opts.math.mixin.lattice.MixinSmearedPerlinNoise",
                 "com.ishland.c2me.opts.worldgen.general.mixin.region.MixinNearbyRegion",
                 "com.ishland.c2me.opts.worldgen.general.mixin.border.MixinUnshiftedSampler",
                 "com.ishland.c2me.opts.worldgen.general.mixin.cave.MixinPerlinStack",
                 "com.ishland.c2me.opts.math.mixin.lattice.MixinPerlinNoise",
                 "com.ishland.c2me.opts.worldgen.general.mixin.density.MixinDensityVolume",
                 "com.ishland.c2me.opts.worldgen.general.mixin.shift.NoiseOffsets",
                 "com.ishland.c2me.opts.worldgen.general.mixin.shift.MixinShiftedXzSampler",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.aquifer.column.MixinNoiseChunk",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.aquifer.column.MixinNoiseConfig",
                 "com.ishland.c2me.opts.natives_math.mixin.MixinLatticedNoiseSampler",
                 "com.ishland.c2me.opts.natives_math.mixin.MixinSampleBuffer",
                 "com.ishland.c2me.opts.natives_math.mixin.MixinAddSampler",
                 "com.ishland.c2me.opts.natives_math.mixin.MixinMinSampler",
                 "com.ishland.c2me.opts.natives_math.mixin.MixinSqueezeSampler",
                 "com.ishland.c2me.base.mixin.access.IInterpolatedNoiseSampler",
                 "com.ishland.c2me.base.mixin.access.IMultiNoiseBiomeSource",
                 "com.ishland.c2me.fixes.worldgen.threading_issues.mixin.threading.MixinStructure",
                 "com.ishland.c2me.base.mixin.access.ICompositeNoiseSampler",
                 "com.ishland.c2me.base.mixin.access.ILatticedNoiseSampler",
                 "com.ishland.c2me.base.mixin.access.IPerlinNoiseSampler",
                 "com.ishland.c2me.base.mixin.access.ISampleBuffer",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.sculk.MixinSculkCursors",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.sculk.MixinCursorOffsets",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.sculk.MixinStateFaceSides",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.sculk.MixinMultifaceSides",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.sculk.ChargeCursorAccess",
                 "com.ishland.c2me.opts.worldgen.general.mixin.region.MixinChunkRegion",
                 "com.ishland.c2me.opts.worldgen.general.mixin.palette.MixinPalettedContainer",
                 "com.ishland.c2me.opts.worldgen.general.mixin.palette.MixinArrayPalette",
                 "com.ishland.c2me.opts.worldgen.general.mixin.palette.MixinChunkTickScheduler",
                 "com.ishland.c2me.base.mixin.access.IChunkTickScheduler",
                 "com.ishland.c2me.opts.worldgen.general.mixin.palette.PaletteProviderAccess",
                 "com.ishland.c2me.opts.worldgen.general.mixin.palette.MixinSavedTagHolder",
                 "com.ishland.c2me.base.mixin.access.INbtCompound",
                 "com.ishland.c2me.base.mixin.access.INbtList",
                 "com.ishland.c2me.opts.allocs.mixin.MixinNbtCompound",
                 "com.ishland.c2me.opts.allocs.mixin.MixinNbtList",
                 "com.ishland.c2me.opts.allocs.mixin.MixinChunkRegionAttributes",
                 "com.ishland.c2me.opts.worldgen.general.mixin.region.BlockPaletteAccess",
                 "com.ishland.c2me.opts.worldgen.general.mixin.region.HeightOwner",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.snow.MixinEnvironmentScanPlacementModifier",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.snow.MatchingBlockTagPredicateAccess",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.snow.OffsetPredicateAccess",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.disk.DiskTargetAccess",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.snow.SturdyAccess",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.lichen.MixinMultifaceGrowthFeature",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.snow.MixinFreezeTopLayerFeature",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.ore.MixinOreFeature",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.ore.OreTagAccess",
                 "com.ishland.c2me.opts.worldgen.general.mixin.placement.MixinDecoration",
                 "com.ishland.c2me.opts.worldgen.general.mixin.placement.MixinDecorationState",
                 "com.ishland.c2me.opts.worldgen.general.mixin.placement.MixinFeaturePlacer",
                 "com.ishland.c2me.opts.worldgen.general.mixin.placement.MixinPlacedFeature",
                 "com.ishland.c2me.opts.worldgen.general.mixin.temperature.MixinBiomeTemperature",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.dungeon.MixinDungeonFeature",
                 "com.ishland.c2me.opts.allocs.mixin.predicates.MixinOffsetPredicate",
                 "com.ishland.c2me.opts.allocs.mixin.MixinUtil",
                 "com.ishland.c2me.opts.chunkio.mixin.MixinAutosave",
                 "com.ishland.c2me.base.mixin.access.IWorld",
                 "com.ishland.c2me.fixes.worldgen.threading_issues.mixin.threading.MixinServerWorld",
                 "com.ishland.c2me.fixes.worldgen.threading_issues.mixin.threading_detections.random_instances.MixinWorld",
                 "com.ishland.c2me.notickvd.mixin.MixinWorld",
                 "com.ishland.c2me.opts.scheduling.mixin.mid_tick_chunk_tasks.MixinServerWorld",
                 "com.ishland.c2me.opts.scheduling.mixin.mid_tick_chunk_tasks.MixinWorld",
                 "com.ishland.c2me.opts.scheduling.mixin.shutdown.MixinServerWorld",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.tlcache.MixinBlock",
                 "com.ishland.c2me.rewrites.chunksystem.mixin.sync_entities.MixinServerWorld",
                 "com.ishland.c2me.opts.worldgen.vanilla.mixin.sculk.MixinWorldgenSpread",
                 "com.ishland.c2me.fixes.worldgen.threading_issues.mixin.threading.MixinChunkRegion",
                 "com.ishland.c2me.fixes.worldgen.threading_issues.mixin.threading_detections.readonly_protection.MixinChunkRegion",
                 "com.ishland.c2me.rewrites.chunksystem.mixin.async_serialization.MixinChunkRegion",
                 "com.ishland.c2me.rewrites.chunksystem.mixin.async_serialization.MixinProtoChunk",
                 "com.ishland.c2me.base.mixin.access.IChunkSection",
                 "com.ishland.c2me.base.mixin.access.IServerLightingProvider",
                 "com.ishland.c2me.threading.lighting.mixin.MixinServerLightingProvider",
                 // Instruments the blocking getChunk overload, not getChunkNow.
                 "com.ishland.c2me.base.mixin.instrumentation.MixinServerChunkManager",
                 "com.ishland.c2me.rewrites.chunksystem.mixin.MixinServerChunkManager",
                 "com.ishland.c2me.rewrites.chunksystem.mixin.MixinThreadedAnvilChunkStorage",
                 "com.ishland.c2me.rewrites.chunksystem.mixin.MixinChunkTaskScheduler",
                 "com.ishland.c2me.rewrites.chunksystem.mixin.MixinLevelPrioritizedQueue",
                 "com.ishland.c2me.rewrites.chunksystem.mixin.MixinServerLightingProvider" -> true;
            default -> false;
        };
    }
}
