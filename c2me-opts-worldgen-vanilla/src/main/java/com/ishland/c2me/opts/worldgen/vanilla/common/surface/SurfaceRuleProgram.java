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

package com.ishland.c2me.opts.worldgen.vanilla.common.surface;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.common.region.SectionData;
import com.ishland.c2me.opts.worldgen.general.mixin.region.BlockPaletteAccess;
import net.minecraft.block.BlockState;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.collection.EmptyPaletteStorage;
import net.minecraft.util.collection.PackedIntegerArray;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.world.BiomeView;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.ArrayPalette;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.Palette;
import net.minecraft.world.chunk.PaletteProvider;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.chunk.SingularPalette;
import net.minecraft.world.gen.surfacebuilder.BlockMaterialRule;
import net.minecraft.world.gen.surfacebuilder.BlockStateRule;
import net.minecraft.world.gen.surfacebuilder.BooleanSupplier;
import net.minecraft.world.gen.surfacebuilder.ConditionMaterialRule;
import net.minecraft.world.gen.surfacebuilder.MaterialRule;
import net.minecraft.world.gen.surfacebuilder.MaterialRuleContext;
import net.minecraft.world.gen.surfacebuilder.SequenceMaterialRule;
import net.minecraft.world.gen.surfacebuilder.StoneDepthMaterialCondition;
import net.minecraft.world.gen.surfacebuilder.SurfaceSampler;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

import java.util.LinkedHashSet;
import java.util.List;

public final class SurfaceRuleProgram {
    private static final BlockStateRule NO_MATCH = (x, y, z) -> null;
    // Both MaterialRules.sequence and the list codec produce these immutable lists.
    private static final Class<?> RULE_LIST = List.of().getClass();
    private static final Class<?> SHORT_RULE_LIST = List.of(Boolean.TRUE).getClass();

    private static final ClassValue<Boolean> UNMODIFIED = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> owner) {
            // A lambda injected by another mod can have the same nest host as the
            // vanilla lambda. In that case the compiled callback must stay opaque.
            try {
                for (var method : owner.getDeclaredMethods()) {
                    var merged = method.getDeclaredAnnotation(MixinMerged.class);
                    if (merged != null && method.getName().contains("lambda$") && !trusted(merged.mixin())) return false;
                }
            } catch (LinkageError | TypeNotPresentException unavailable) {
                return false;
            }
            // The lazy predicates keep their evaluation and memory in superclasses.
            for (Class<?> type = owner; type != null && type != Object.class && type != Record.class; type = type.getSuperclass()) {
                if (!WorldgenMixins.unmodifiedExcept(SurfaceRuleProgram::trusted, type)) return false;
            }
            return true;
        }
    };

    private static boolean trusted(String mixin) {
        // C2ME's own wrapper changes only the source of the random
        // draw in the middle band. We still run that exact code.
        return mixin.startsWith("com.ishland.c2me.opts.worldgen.vanilla.mixin.surface.")
                || mixin.equals("com.ishland.c2me.opts.worldgen.general.mixin.random_instances.MixinVerticalGradientCondition");
    }

    public static boolean unmodified(Class<?> owner) {
        return UNMODIFIED.get(owner);
    }

    private SurfaceRuleProgram() {
    }

    /** A rule that can certify a run of one material within a ground column. */
    public interface UniformRule extends BlockStateRule {
        /**
         * For ground at y with stone above it up to depthAbove blocks and down to groundBottom: every height from
         * the returned one up to y gets {@link #uniformState}(y); above y if there is none.
         */
        int uniformBottom(int y, int depthAbove, int groundBottom, int fluidHeight);

        /** Read immediately after a successful uniformBottom at the same position. */
        BlockState uniformState(int y);
    }

    private record Constant(BlockState state) implements UniformRule {
        @Override public BlockState tryApply(int x, int y, int z) {
            return state;
        }

        @Override public int uniformBottom(int y, int depthAbove, int groundBottom, int fluidHeight) {
            return Integer.MIN_VALUE;
        }

        @Override public BlockState uniformState(int y) {
            return state;
        }
    }

    public enum ConstantTest implements BooleanSupplier {
        NEVER, ALWAYS;

        @Override
        public boolean get() {
            return this == ALWAYS;
        }
    }

    public static boolean isVanillaClosure(Object evaluator, Class<?> owner) {
        // Ask about the owner first: that logs why the shortcut steps back when another mod changed it.
        if (evaluator == null || !unmodified(owner)) return false;
        Class<?> type = evaluator.getClass();
        return type.isHidden() && type.getNestHost() == owner;
    }

    public static BlockStateRule compileInactive(MaterialRule rule, MaterialRuleContext context) {
        compileForEffects(rule, context);
        return NO_MATCH;
    }

    // An unreachable evaluator can be discarded, but not the work that creates it:
    // conditions can bind noise/RNG, and ore rules prefill density caches. Walk only
    // known structural nodes; compile opaque nodes normally and in the original order.
    private static void compileForEffects(MaterialRule rule, MaterialRuleContext context) {
        if (rule instanceof ConditionMaterialRule guard && unmodified(ConditionMaterialRule.class)) {
            guard.ifTrue().getPredicate(context);
            compileForEffects(guard.thenRun(), context);
            return;
        }
        if (rule instanceof SequenceMaterialRule sequence && unmodified(SequenceMaterialRule.class)) {
            List<MaterialRule> children = sequence.sequence();
            if (children != null && (children.getClass() == RULE_LIST || children.getClass() == SHORT_RULE_LIST)) {
                for (int i = 0, end = children.size(); i < end; i++) {
                    compileForEffects(children.get(i), context);
                }
                return;
            }
        }
        if (rule instanceof MaterialRule.RegisteredRule wrapper && unmodified(MaterialRule.RegisteredRule.class)) {
            compileForEffects(wrapper.holder().value(), context);
            return;
        }
        rule.getBlockStateRule(context);
    }

    private static BlockState constantState(BlockStateRule rule) {
        return rule instanceof BlockMaterialRule block && unmodified(BlockMaterialRule.class) ? block.resultState() : null;
    }

    public static BlockStateRule conditional(BooleanSupplier test, BlockStateRule followup) {
        if (test == ConstantTest.NEVER) return NO_MATCH;
        if (test == ConstantTest.ALWAYS) return followup;
        int count = followup instanceof Shape shape ? 1 + shape.count() : 1;
        return new Guard(test, followup, count);
    }

    public static BlockStateRule sequence(BlockStateRule[] children, BlockStateRule fallback) {
        int count = 0;
        int end = children.length;
        BlockStateRule first = NO_MATCH;
        boolean multiple = false;
        // Children have already all been compiled, including unreachable suffixes.
        for (int i = 0; i < end; i++) {
            BlockStateRule child = children[i];
            if (child == NO_MATCH) continue;
            if (child == null) return fallback;
            if (first == NO_MATCH) {
                first = child;
            } else {
                multiple = true;
            }
            count += child instanceof Shape shape ? shape.count() : 1;
            if (constantState(child) != null) {
                end = i + 1;
                break;
            }
        }
        return multiple ? new Sequence(children, end, count) : first;
    }

    public static BlockStateRule link(BlockStateRule root, BiomeView biomes, MaterialRuleContext context) {
        if (root instanceof Sequence sequence && sequence.children.length == 6 && sequence.end == 6) {
            BlockStateRule[] nodes = sequence.children;
            if (nodes[0] instanceof Guard foundation && nodes[1] instanceof OreWitness a
                    && nodes[2] instanceof OreWitness b && a.matchesGrid(b) && nodes[3] instanceof Guard upper) {
                BlockStateRule surface = linear(upper.followup);
                BlockStateRule height = heightLayers(foundation, a, b, upper.test, surface, nodes[4], nodes[5], biomes, context);
                return height != null ? height
                        : new Layers(foundation, a, b, upper.test, surface, linear(nodes[4]), nodes[5]);
            }
        }
        BlockState constant = constantState(root);
        return constant != null ? new Constant(constant) : linear(root);
    }

    private static BlockStateRule heightLayers(Guard foundation, OreWitness first, OreWitness second,
                                              BooleanSupplier upper, BlockStateRule surface,
                                              BlockStateRule strata, BlockStateRule fallback,
                                              BiomeView biomes, MaterialRuleContext context) {
        if (!(foundation.test instanceof ScalarSurfaceTests.VerticalBand foundationBand)) return null;
        BlockState foundationState = constantState(foundation.followup);
        BlockState fallbackState = constantState(fallback);
        if (foundationState == null || fallbackState == null) return null;

        Sequence sequence = strata instanceof Sequence s ? s : null;
        int tail = 0;
        if (sequence != null) {
            tail = sequence.end - 1;
            while (sequence.children[tail] == NO_MATCH) tail--;
            strata = sequence.children[tail];
        }
        if (!(strata instanceof Guard gradient)
                || !(gradient.test instanceof ScalarSurfaceTests.VerticalBand gradientBand)) return null;
        BlockState gradientState = constantState(gradient.followup);
        if (gradientState == null) return null;

        BlockStateRule strataPrefix = null;
        BiomeGates biomeGates = null;
        if (sequence != null) {
            Step[] steps = new Step[sequence.count - gradient.count];
            sequence.emit(steps, 0, tail);
            strataPrefix = CaveBands.compile(steps);
            biomeGates = BiomeGates.of(biomes, steps, 0, steps.length, context);
        }
        return new HeightLayers(foundationBand, foundationState, first, second, upper, surface, DepthGates.of(surface),
                Cover.of(surface, context, biomes), strataPrefix, biomeGates, gradientBand, gradientState, fallbackState);
    }

    /** Adjacent threshold rules on one cached noise supplier see the same
     * sample. The first inclusive interval wins, including at shared edges. */
    private record CaveBands(Step[] steps) implements BlockStateRule {
        static BlockStateRule compile(Step[] steps) {
            for (int pc = 0; pc < steps.length;) {
                int end = steps.length;
                if (steps[pc].test instanceof ScalarSurfaceTests.DirectBiome) {
                    end = steps[pc++].onFalse;
                }
                if (pc >= end || !(steps[pc].test instanceof ScalarSurfaceTests.NoiseRange first)) {
                    return new Linked(steps);
                }
                for (; pc < end; pc++) {
                    Step step = steps[pc];
                    if (!(step.test instanceof ScalarSurfaceTests.NoiseRange test) || test.noise() != first.noise()
                            || step.onFalse != pc + 1 || constantState(step.callback) == null) return new Linked(steps);
                }
            }
            return new CaveBands(steps);
        }

        @Override public BlockState tryApply(int x, int y, int z) {
            for (int pc = 0; pc < steps.length;) {
                int end = steps.length;
                if (steps[pc].test instanceof ScalarSurfaceTests.DirectBiome gate) {
                    end = steps[pc++].onFalse;
                    if (!gate.get()) {
                        pc = end;
                        continue;
                    }
                }
                double value = ((ScalarSurfaceTests.NoiseRange) steps[pc].test).noise().getAsDouble();
                for (; pc < end; pc++) {
                    Step step = steps[pc];
                    if (((ScalarSurfaceTests.NoiseRange) step.test).matches(value)) {
                        return ((BlockMaterialRule) step.callback).resultState();
                    }
                }
            }
            return null;
        }
    }

    /** A cave biome elsewhere in the chunk need not disable spans in this section.
     * Every top-level branch preceding the deep stone gradient must be biome guarded. */
    private static final class BiomeGates {
        private static final boolean PLAIN = WorldgenMixins.unmodified(SurfaceSampler.class, "<init>")
                && WorldgenMixins.unmodified(MaterialRuleContext.class, "<init>", "getCurrentBiome", "getBlockX", "getBlockZ")
                && WorldgenMixins.unmodified(ProtoChunk.class, "getBiome", "getSection", "getSectionIndex",
                "isOutOfHeightLimit", "getBottomY", "getTopYInclusive", "getMaxStatus")
                && WorldgenMixins.unmodified(ChunkSection.class, "getBiome", "getBiomeContainer")
                && WorldgenMixins.unmodified(PalettedContainer.class, "get")
                && WorldgenMixins.unmodified(ChunkSectionPos.class, "getLocalCoord")
                && WorldgenMixins.unmodified(ArrayPalette.class, SingularPalette.class, PackedIntegerArray.class, EmptyPaletteStorage.class);

        private final ProtoChunk chunk;
        private final Step[] steps;
        private final int from, end;
        private final MaterialRuleContext context;
        private Class<?> provider;
        private BlockState alternate;
        private boolean useAlternate;
        private int allOpen = Integer.MIN_VALUE;
        // Direct holder sets are immutable. In a mixed section, usually one
        // cave and one ordinary biome alternate, in either palette order.
        private RegistryEntry<Biome> accepted;
        private RegistryEntry<Biome> rejected;

        private BiomeGates(ProtoChunk chunk, Step[] steps, int from, int end, MaterialRuleContext context) {
            this.chunk = chunk;
            this.steps = steps;
            this.from = from;
            this.end = end;
            this.context = context;
        }

        static BiomeGates of(BiomeView view, Step[] steps, int from, int end, MaterialRuleContext context) {
            if (!PLAIN || !(view instanceof ProtoChunk chunk) || chunk.getClass() != ProtoChunk.class
                    || !chunk.getMaxStatus().isAtLeast(ChunkStatus.BIOMES)) return null;
            for (int pc = from; pc < end; pc = steps[pc].onFalse) {
                if (steps[pc].onFalse > end || !(steps[pc].test instanceof ScalarSurfaceTests.DirectBiome test)
                        || test.context != context) return null;
            }
            return new BiomeGates(chunk, steps, from, end, context);
        }

        @SuppressWarnings("unchecked")
        int spanBottom(int bottom, int y) {
            useAlternate = false;
            // A veto only sends us back to the ordinary rule, so it can be remembered.
            if (allOpen == (y >> 4) || chunk.isOutOfHeightLimit(y)) return y + 1;
            ChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
            if (section.getClass() != ChunkSection.class) return y + 1;
            var biomes = section.getBiomeContainer();
            if (biomes.getClass() != PalettedContainer.class) return y + 1;
            var strategy = ((BlockPaletteAccess) biomes).c2me$blockStrategy();
            if (provider != strategy.getClass()) {
                if (strategy.getClass().getNestHost() != PaletteProvider.class) return y + 1;
                provider = strategy.getClass();
            }
            if (strategy.getSideLength() != 16) return y + 1;
            // A callback in an earlier column may have changed either the palette or
            // its storage. Do not retain the mask or the snapshot across a rule call.
            var data = SectionData.snapshot((PalettedContainer<?>) biomes);
            if (data == null) return y + 1;
            var palette = (Palette<RegistryEntry<Biome>>) data.palette();
            bottom = Math.max(bottom, y & ~15);
            if (palette.getClass() == SingularPalette.class && data.storage().getClass() == EmptyPaletteStorage.class) {
                var entry = palette.get(0);
                if (entry.getClass() != RegistryEntry.Reference.class) return y + 1;
                if (!open(entry)) return bottom;
                return openBottom(bottom, y);
            }
            if (palette.getClass() != ArrayPalette.class || data.storage().getClass() != PackedIntegerArray.class
                    || palette.getSize() > Integer.SIZE) {
                return y + 1;
            }
            int active = 0;
            for (int i = 0; i < palette.getSize(); i++) {
                var entry = palette.get(i);
                if (entry.getClass() != RegistryEntry.Reference.class) return y + 1;
                if (open(entry)) active |= 1 << i;
            }
            if (active == 0) return bottom;
            if (Integer.bitCount(active) == palette.getSize()) return openBottom(bottom, y);

            // A cave elsewhere in this section is irrelevant. Only stop at the
            // first matching biome in this column of the block-resolution grid.
            int column = (context.getBlockZ() & 15) << 4 | (context.getBlockX() & 15);
            if (alternate != null && (active & (1 << data.storage().get((y & 15) << 8 | column))) != 0) {
                useAlternate = true;
                active = ~active;
            }
            for (int at = y; at >= bottom; at--) {
                int id = data.storage().get((at & 15) << 8 | column);
                if ((active & (1 << id)) != 0) return at + 1;
            }
            return bottom;
        }

        private int openBottom(int bottom, int y) {
            if (alternate != null) {
                useAlternate = true;
                return bottom;
            }
            allOpen = y >> 4;
            return y + 1;
        }

        private boolean open(RegistryEntry<Biome> entry) {
            if (entry == rejected) return false;
            if (entry == accepted) return true;
            for (int pc = from; pc < end; pc = steps[pc].onFalse) {
                if (((ScalarSurfaceTests.DirectBiome) steps[pc].test).contains(entry)) {
                    accepted = entry;
                    return true;
                }
            }
            rejected = entry;
            return false;
        }
    }

    /** Stone depth tests of which one has to pass before a program can produce anything. */
    private record DepthGates(ScalarSurfaceTests.StoneDepth[] tests) {
        // Null when some result does not sit behind such a test, or a test in front of them is not vanilla.
        static DepthGates of(BlockStateRule rule) {
            if (!(rule instanceof Linked linked)) return null;
            var gates = new LinkedHashSet<ScalarSurfaceTests.StoneDepth>();
            int gatedEnd = 0;
            for (int pc = 0; pc < linked.steps.length; pc++) {
                if (pc < gatedEnd) continue;
                Step step = linked.steps[pc];
                if (step.test instanceof ScalarSurfaceTests.StoneDepth gate) {
                    gates.add(gate);
                    gatedEnd = step.onFalse;
                } else if (step.callback != null || step.test != null && !vanillaTest(step.test)) {
                    return null;
                }
            }
            return new DepthGates(gates.toArray(ScalarSurfaceTests.StoneDepth[]::new));
        }

        private static boolean vanillaTest(BooleanSupplier test) {
            if (test == ConstantTest.ALWAYS) return true;
            Class<?> type = test.getClass();
            Class<?> host = type.getNestHost();
            return host == ScalarSurfaceTests.class || (host == MaterialRuleContext.class
                    || host.getPackageName().equals(StoneDepthMaterialCondition.class.getPackageName()))
                    && unmodified(host) && unmodified(type);
        }

        // The lowest height in [bottom, y] down to which every gate stays shut; above y if one is open at y.
        int shutBottom(int bottom, int y, int depthAbove, int groundBottom) {
            for (ScalarSurfaceTests.StoneDepth gate : tests) {
                if (!gate.ceiling()) {
                    if (depthAbove <= gate.limit()) return y + 1;
                } else {
                    // A datapack offset can put the limit at Integer.MAX_VALUE.
                    long open = (long) groundBottom + gate.limit();
                    if (open > y) return y + 1;
                    bottom = (int) Math.max(bottom, open);
                }
            }
            return bottom;
        }
    }

    /** In the common surface program, below the first stone the only branch
     * before a fixed cover (typically dirt) is the check for deep water. */
    private static final class Cover {
        private final ScalarSurfaceTests.WaterHeight water;
        private final ScalarSurfaceTests.StoneDepth depth;
        private final BiomeGates exceptions;
        private final BlockState state;
        private boolean selected;

        private Cover(ScalarSurfaceTests.WaterHeight water, ScalarSurfaceTests.StoneDepth depth,
                      BiomeGates exceptions, BlockState state) {
            this.water = water;
            this.depth = depth;
            this.exceptions = exceptions;
            this.state = state;
        }

        static Cover of(BlockStateRule surface, MaterialRuleContext context, BiomeView biomes) {
            if (!(surface instanceof Linked linked)) return null;
            ScalarSurfaceTests.WaterHeight water = null;
            for (int pc = 0; pc < linked.steps.length;) {
                Step step = linked.steps[pc];
                if (step.test instanceof ScalarSurfaceTests.StoneDepth depth && depth.context() == context
                        && !depth.ceiling() && depth.secondaryDepthRange() == 0) {
                    if (!depth.addSurfaceDepth() && depth.offset() == 0) {
                        // At depth > 1 an on-floor test always takes the false jump.
                        pc = step.onFalse;
                        continue;
                    }
                    if (step.callback != null) {
                        BlockState state = constantState(step.callback);
                        return state == null ? null : new Cover(water, depth, null, state);
                    }
                    // A run can also end in the default cover after biome-specific
                    // alternatives, provided none of those gates opens at its cells.
                    int tail = step.onFalse - 1;
                    if (tail <= pc || linked.steps[tail].test != null) return null;
                    BlockState state = constantState(linked.steps[tail].callback);
                    if (state == null) return null;
                    BiomeGates gates = BiomeGates.of(biomes, linked.steps, pc + 1, tail, context);
                    if (gates == null) return null;
                    gates.alternate = commonCover(linked.steps, pc + 1, tail, context);
                    return new Cover(water, depth, gates, state);
                }
                if (water != null || !(step.test instanceof ScalarSurfaceTests.WaterHeight check)
                        || check.context() != context || !check.addStoneDepth() || step.callback != null) return null;
                water = check;
                pc++;
            }
            return null;
        }

        // Distinct biome guards can select the same material. A branch may
        // have a different ceiling block: keep that last block out of the proof.
        private static BlockState commonCover(Step[] steps, int from, int end, MaterialRuleContext context) {
            BlockState common = null;
            for (int pc = from; pc < end; pc = steps[pc].onFalse) {
                Step step = steps[pc];
                BlockState state = constantState(step.callback);
                if (state == null && step.onFalse == pc + 3 && steps[pc + 2].test == null
                        && steps[pc + 1].onFalse == pc + 2
                        && steps[pc + 1].test instanceof ScalarSurfaceTests.StoneDepth ceiling
                        && ceiling.context() == context && ceiling.ceiling() && ceiling.offset() == 0
                        && !ceiling.addSurfaceDepth() && ceiling.secondaryDepthRange() == 0) {
                    state = constantState(steps[pc + 2].callback);
                }
                if (state == null || common != null && state != common) return null;
                common = state;
            }
            return common;
        }

        int bottom(int y, int depthAbove, int fluidHeight, int lower, int groundBottom) {
            // y + depthAbove does not change while descending through this run.
            if (water != null && !water.matches(fluidHeight, y + depthAbove)) return y + 1;
            int limit = depth.limit();
            if (depthAbove > limit) return y + 1;
            int bottom = (int) Math.max(lower, (long) y + depthAbove - limit);
            if (exceptions == null) return bottom;
            if (exceptions.alternate != null) bottom = Math.max(bottom, groundBottom + 1);
            return bottom > y ? bottom : exceptions.spanBottom(bottom, y);
        }
    }

    private record HeightLayers(ScalarSurfaceTests.VerticalBand foundation, BlockState foundationState,
                                OreWitness first, OreWitness second, BooleanSupplier upper,
                                BlockStateRule surface, DepthGates surfaceGates, Cover cover, BlockStateRule strataPrefix, BiomeGates biomeGates,
                                ScalarSurfaceTests.VerticalBand gradient, BlockState gradientState,
                                BlockState fallbackState) implements UniformRule {
        // Where the surface rules cannot apply (below the preliminary surface, or too deep in the stone),
        // outside both gradients and away from veins only the deepslate split is left.
        @Override public int uniformBottom(int y, int depthAbove, int groundBottom, int fluidHeight) {
            int bottom = foundation.uniformBottom(y);
            if (bottom > y) return bottom;
            if (foundation.at(y)) return bottom;
            if ((strataPrefix != null && biomeGates == null)
                    || !(upper instanceof ScalarSurfaceTests.AboveSurface above)) {
                return y + 1;
            }
            int preliminary = above.context().estimateSurfaceHeight();
            if (y >= preliminary) {
                if (cover != null && depthAbove > 1) {
                    int start = cover.bottom(y, depthAbove, fluidHeight, Math.max(bottom, preliminary), groundBottom);
                    if (start <= y) {
                        int low = first.missBottom(second, start, y);
                        cover.selected = true;
                        return low;
                    }
                }
                if (surfaceGates == null) return y + 1;
                bottom = surfaceGates.shutBottom(bottom, y, depthAbove, groundBottom);
                if (bottom > y) return bottom;
            }
            bottom = Math.max(bottom, gradient.uniformBottom(y));
            if (bottom > y) return bottom;
            bottom = first.missBottom(second, bottom, y);
            if (biomeGates != null && bottom <= y) bottom = biomeGates.spanBottom(Math.max(bottom, groundBottom), y);
            if (cover != null) cover.selected = false;
            return bottom;
        }

        @Override public BlockState uniformState(int y) {
            if (foundation.at(y)) return foundationState;
            if (cover != null && cover.selected) {
                return cover.exceptions != null && cover.exceptions.useAlternate ? cover.exceptions.alternate : cover.state;
            }
            return gradient.at(y) ? gradientState : fallbackState;
        }

        @Override public BlockState tryApply(int x, int y, int z) {
            if (foundation.get()) return foundationState;
            BlockState result = first.pairedMiss(second) ? null : first.tryPair(second, x, y, z);
            if (result != null) return result;
            // Keep the preliminary-surface sample (and its lazy cache) in its original place.
            if (upper.get()) {
                result = surface.tryApply(x, y, z);
                if (result != null) return result;
            }
            if (strataPrefix != null) {
                result = strataPrefix.tryApply(x, y, z);
                if (result != null) return result;
            }
            // Read the context here, after the earlier callbacks: their return value
            // and the evaluator's y argument do not prove the context is unchanged.
            return gradient.get() ? gradientState : fallbackState;
        }
    }

    private record Layers(Guard foundation, OreWitness first, OreWitness second, BooleanSupplier upper,
                          BlockStateRule surface, BlockStateRule strata, BlockStateRule fallback) implements BlockStateRule {
        @Override public BlockState tryApply(int x, int y, int z) {
            BlockState result = foundation.tryApply(x,y,z);
            if (result != null) return result;
            result = first.tryPair(second,x,y,z);
            if (result != null) return result;
            if (upper.get()) {
                result = surface.tryApply(x,y,z);
                if (result != null) return result;
            }
            result = strata.tryApply(x,y,z);
            return result != null ? result : fallback.tryApply(x,y,z);
        }
    }

    private static BlockStateRule linear(BlockStateRule root) {
        if (!(root instanceof Shape shape) || shape.count() == 1) return root;
        Step[] steps = new Step[shape.count()];
        shape.emit(steps, 0);
        return new Linked(steps);
    }

    private interface Shape extends BlockStateRule {
        int count();

        int emit(Step[] steps, int pc);
    }

    private record Guard(BooleanSupplier test, BlockStateRule followup, int count) implements Shape {
        @Override
        public int emit(Step[] steps, int pc) {
            if (this.followup instanceof Shape shape) {
                // A false guard jumps over its entire subtree, not just its first arm.
                int end = shape.emit(steps, pc + 1);
                steps[pc] = new Step(this.test, end, null);
                return end;
            }
            emitLeaf(steps, pc, this.test, this.followup);
            return pc + 1;
        }

        @Override
        public BlockState tryApply(int x, int y, int z) {
            return this.test.get() ? this.followup.tryApply(x, y, z) : null;
        }
    }

    private record Sequence(BlockStateRule[] children, int end, int count) implements Shape {
        @Override
        public int emit(Step[] steps, int pc) {
            return emit(steps, pc, this.end);
        }

        private int emit(Step[] steps, int pc, int end) {
            for (int i = 0; i < end; i++) {
                BlockStateRule child = this.children[i];
                if (child == NO_MATCH) continue;
                if (child instanceof Shape shape) {
                    pc = shape.emit(steps, pc);
                } else {
                    emitLeaf(steps, pc++, null, child);
                }
            }
            return pc;
        }

        @Override
        public BlockState tryApply(int x, int y, int z) {
            for (int i = 0; i < this.end; i++) {
                BlockState result = this.children[i].tryApply(x, y, z);
                if (result != null) return result;
            }
            return null;
        }
    }

    private static void emitLeaf(Step[] steps, int pc, BooleanSupplier test, BlockStateRule rule) {
        steps[pc] = new Step(test, pc + 1, rule == NO_MATCH ? null : rule);
    }

    private record Step(BooleanSupplier test, int onFalse, BlockStateRule callback) {
        // Let the two frequent column tests inline even when the same program
        // also visits arbitrary water, noise, temperature and mod predicates.
        private boolean matches() {
            if (test instanceof ScalarSurfaceTests.DirectBiome biome) return biome.get();
            if (test instanceof ScalarSurfaceTests.StoneDepth depth) return depth.get();
            return test == null || test.get();
        }
    }

    private record Linked(Step[] steps) implements BlockStateRule {
        @Override
        public BlockState tryApply(int x, int y, int z) {
            Step[] steps = this.steps;
            for (int pc = 0; pc < steps.length; ) {
                Step step = steps[pc];
                if (!step.matches()) {
                    pc = step.onFalse;
                    continue;
                }
                if (step.callback != null) {
                    BlockState result = step.callback.tryApply(x, y, z);
                    if (result != null) return result;
                }
                pc++;
            }
            return null;
        }
    }
}
