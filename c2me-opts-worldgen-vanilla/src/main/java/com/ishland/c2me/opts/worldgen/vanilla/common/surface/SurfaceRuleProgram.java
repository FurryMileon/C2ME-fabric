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
import net.minecraft.block.BlockState;
import net.minecraft.world.gen.surfacebuilder.BlockMaterialRule;
import net.minecraft.world.gen.surfacebuilder.BlockStateRule;
import net.minecraft.world.gen.surfacebuilder.BooleanSupplier;
import net.minecraft.world.gen.surfacebuilder.ConditionMaterialRule;
import net.minecraft.world.gen.surfacebuilder.MaterialRule;
import net.minecraft.world.gen.surfacebuilder.MaterialRuleContext;
import net.minecraft.world.gen.surfacebuilder.SequenceMaterialRule;
import net.minecraft.world.gen.surfacebuilder.StoneDepthMaterialCondition;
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

    /** A rule that can tell where, in the context's column, its result depends on nothing but the height. */
    public interface UniformRule extends BlockStateRule {
        /**
         * For ground at y with stone above it up to depthAbove blocks and down to groundBottom: every height from
         * the returned one up to y gets {@link #uniformState}(y); above y if there is none.
         */
        int uniformBottom(int y, int depthAbove, int groundBottom);

        BlockState uniformState(int y);
    }

    private record Constant(BlockState state) implements UniformRule {
        @Override public BlockState tryApply(int x, int y, int z) {
            return state;
        }

        @Override public int uniformBottom(int y, int depthAbove, int groundBottom) {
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

    public static BlockStateRule link(BlockStateRule root) {
        if (root instanceof Sequence sequence && sequence.children.length == 6 && sequence.end == 6) {
            BlockStateRule[] nodes = sequence.children;
            if (nodes[0] instanceof Guard foundation && nodes[1] instanceof OreWitness a
                    && nodes[2] instanceof OreWitness b && a.matchesGrid(b) && nodes[3] instanceof Guard upper) {
                BlockStateRule surface = linear(upper.followup);
                BlockStateRule height = heightLayers(foundation, a, b, upper.test, surface, nodes[4], nodes[5]);
                return height != null ? height
                        : new Layers(foundation, a, b, upper.test, surface, linear(nodes[4]), nodes[5]);
            }
        }
        BlockState constant = constantState(root);
        return constant != null ? new Constant(constant) : linear(root);
    }

    private static BlockStateRule heightLayers(Guard foundation, OreWitness first, OreWitness second,
                                              BooleanSupplier upper, BlockStateRule surface,
                                              BlockStateRule strata, BlockStateRule fallback) {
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
        if (sequence != null) {
            Step[] steps = new Step[sequence.count - gradient.count];
            sequence.emit(steps, 0, tail);
            strataPrefix = new Linked(steps);
        }
        return new HeightLayers(foundationBand, foundationState, first, second, upper, surface, DepthGates.of(surface),
                strataPrefix, gradientBand, gradientState, fallbackState);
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

    private record HeightLayers(ScalarSurfaceTests.VerticalBand foundation, BlockState foundationState,
                                OreWitness first, OreWitness second, BooleanSupplier upper,
                                BlockStateRule surface, DepthGates surfaceGates, BlockStateRule strataPrefix,
                                ScalarSurfaceTests.VerticalBand gradient, BlockState gradientState,
                                BlockState fallbackState) implements UniformRule {
        // Where the surface rules cannot apply (below the preliminary surface, or too deep in the stone),
        // outside both gradients and away from veins only the deepslate split is left.
        @Override public int uniformBottom(int y, int depthAbove, int groundBottom) {
            int bottom = Math.max(foundation.floor() + 1, foundation.ceiling());
            if (y < bottom || strataPrefix != null || !(upper instanceof ScalarSurfaceTests.AboveSurface above)) {
                return y + 1;
            }
            if (y >= above.context().estimateSurfaceHeight()) {
                if (surfaceGates == null) return y + 1;
                bottom = surfaceGates.shutBottom(bottom, y, depthAbove, groundBottom);
                if (bottom > y) return bottom;
            }
            int plain = Math.max(gradient.floor() + 1, gradient.ceiling());
            if (y >= plain) {
                bottom = Math.max(bottom, plain);
            } else if (y > gradient.floor()) {
                return y + 1;
            }
            return first.missBottom(second, bottom, y);
        }

        @Override public BlockState uniformState(int y) {
            return y > gradient.floor() ? fallbackState : gradientState;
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
    }

    private record Linked(Step[] steps) implements BlockStateRule {
        @Override
        public BlockState tryApply(int x, int y, int z) {
            Step[] steps = this.steps;
            for (int pc = 0; pc < steps.length; ) {
                Step step = steps[pc];
                if (step.test != null && !step.test.get()) {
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
