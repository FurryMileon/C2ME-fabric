// SPDX-License-Identifier: LGPL-3.0-only

package com.ishland.c2me.opts.worldgen.kernels.surface;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.condition.ConditionEvaluator;
import net.minecraft.world.level.levelgen.material.rule.BlockRule;
import net.minecraft.world.level.levelgen.material.rule.ConditionRule;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import net.minecraft.world.level.levelgen.material.rule.SequenceRule;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

import java.util.List;

public final class SurfaceProgram {
    private static final RuleEvaluator NO_MATCH = (x, y, z) -> null;
    // Both MaterialRules.sequence and the list codec produce these immutable lists.
    private static final Class<?> RULE_LIST = List.of().getClass();
    private static final Class<?> SHORT_RULE_LIST = List.of(Boolean.TRUE).getClass();

    // A lambda injected by another mod can have the same nest host as the
    // vanilla lambda. In that case the compiled callback must stay opaque.
    private static final ClassValue<Boolean> UNMODIFIED = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> owner) {
            for (var method : owner.getDeclaredMethods()) {
                var merged = method.getDeclaredAnnotation(MixinMerged.class);
                if (merged == null) continue;
                String name = merged.mixin();
                if (name.startsWith("com.ishland.c2me.opts.worldgen.kernels.surface.mixin.")) continue;
                // C2ME's own wrapper changes only the source of the random
                // draw in the middle band. We still run that exact code.
                if (!name.equals("com.ishland.c2me.opts.worldgen.general.mixin.random_instances.MixinVerticalGradientCondition")) {
                    return false;
                }
            }
            return true;
        }
    };

    public static boolean unmodified(Class<?> owner) {
        return UNMODIFIED.get(owner);
    }

    private SurfaceProgram() {
    }

    public enum ConstantTest implements ConditionEvaluator {
        NEVER, ALWAYS;

        @Override
        public boolean test() {
            return this == ALWAYS;
        }
    }

    public static boolean isVanillaClosure(Object evaluator, Class<?> owner) {
        if (evaluator == null) return false;
        Class<?> type = evaluator.getClass();
        return type.isHidden() && type.getNestHost() == owner && unmodified(owner);
    }

    public static RuleEvaluator compileInactive(MaterialRule rule, MaterialRuleContext context) {
        compileForEffects(rule, context);
        return NO_MATCH;
    }

    // An unreachable evaluator can be discarded, but not the work that creates it:
    // conditions can bind noise/RNG, and ore rules prefill density caches. Walk only
    // known structural nodes; compile opaque nodes normally and in the original order.
    private static void compileForEffects(MaterialRule rule, MaterialRuleContext context) {
        if (rule instanceof ConditionRule guard && unmodified(ConditionRule.class)) {
            guard.ifTrue().compile(context);
            compileForEffects(guard.thenRun(), context);
            return;
        }
        if (rule instanceof SequenceRule sequence && unmodified(SequenceRule.class)) {
            List<MaterialRule> children = sequence.sequence();
            if (children != null && (children.getClass() == RULE_LIST || children.getClass() == SHORT_RULE_LIST)) {
                for (int i = 0, end = children.size(); i < end; i++) {
                    compileForEffects(children.get(i), context);
                }
                return;
            }
        }
        if (rule instanceof MaterialRule.HolderHolder wrapper && unmodified(MaterialRule.HolderHolder.class)) {
            compileForEffects(wrapper.holder().value(), context);
            return;
        }
        rule.compile(context);
    }

    private static BlockState constantState(RuleEvaluator rule) {
        return rule instanceof BlockRule block && unmodified(BlockRule.class) ? block.resultState() : null;
    }

    public static RuleEvaluator conditional(ConditionEvaluator test, RuleEvaluator followup) {
        if (test == ConstantTest.NEVER) return NO_MATCH;
        if (test == ConstantTest.ALWAYS) return followup;
        int count = followup instanceof Shape shape ? 1 + shape.count() : 1;
        return new Guard(test, followup, count);
    }

    public static RuleEvaluator sequence(RuleEvaluator[] children, RuleEvaluator fallback) {
        int count = 0;
        int end = children.length;
        RuleEvaluator first = NO_MATCH;
        boolean multiple = false;
        // Children have already all been compiled, including unreachable suffixes.
        for (int i = 0; i < end; i++) {
            RuleEvaluator child = children[i];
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

    public static RuleEvaluator link(RuleEvaluator root) {
        if (root instanceof Sequence sequence && sequence.children.length == 6 && sequence.end == 6) {
            RuleEvaluator[] nodes = sequence.children;
            if (nodes[0] instanceof Guard foundation && nodes[1] instanceof OreWitness a
                    && nodes[2] instanceof OreWitness b && a.matchesGrid(b) && nodes[3] instanceof Guard upper) {
                RuleEvaluator surface = linear(upper.followup);
                RuleEvaluator height = heightLayers(foundation, a, b, upper.test, surface, nodes[4], nodes[5]);
                return height != null ? height
                        : new Layers(foundation, a, b, upper.test, surface, linear(nodes[4]), nodes[5]);
            }
        }
        return linear(root);
    }

    private static RuleEvaluator heightLayers(Guard foundation, OreWitness first, OreWitness second,
                                              ConditionEvaluator upper, RuleEvaluator surface,
                                              RuleEvaluator strata, RuleEvaluator fallback) {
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

        RuleEvaluator strataPrefix = null;
        if (sequence != null) {
            Step[] steps = new Step[sequence.count - gradient.count];
            sequence.emit(steps, 0, tail);
            strataPrefix = new Linked(steps);
        }
        return new HeightLayers(foundationBand, foundationState, first, second, upper, surface, strataPrefix,
                gradientBand, gradientState, fallbackState);
    }

    private record HeightLayers(ScalarSurfaceTests.VerticalBand foundation, BlockState foundationState,
                                OreWitness first, OreWitness second, ConditionEvaluator upper,
                                RuleEvaluator surface, RuleEvaluator strataPrefix,
                                ScalarSurfaceTests.VerticalBand gradient, BlockState gradientState,
                                BlockState fallbackState) implements RuleEvaluator {
        @Override public BlockState tryApply(int x, int y, int z) {
            if (foundation.test()) return foundationState;
            BlockState result = first.pairedMiss(second) ? null : first.tryPair(second, x, y, z);
            if (result != null) return result;
            // Keep the preliminary-surface sample (and its lazy cache) in its original place.
            if (upper.test()) {
                result = surface.tryApply(x, y, z);
                if (result != null) return result;
            }
            if (strataPrefix != null) {
                result = strataPrefix.tryApply(x, y, z);
                if (result != null) return result;
            }
            // Read the context here, after the earlier callbacks: their return value
            // and the evaluator's y argument do not prove the context is unchanged.
            return gradient.test() ? gradientState : fallbackState;
        }
    }

    private record Layers(Guard foundation, OreWitness first, OreWitness second, ConditionEvaluator upper,
                          RuleEvaluator surface, RuleEvaluator strata, RuleEvaluator fallback) implements RuleEvaluator {
        @Override public BlockState tryApply(int x, int y, int z) {
            BlockState result = foundation.tryApply(x,y,z);
            if (result != null) return result;
            result = first.tryPair(second,x,y,z);
            if (result != null) return result;
            if (upper.test()) {
                result = surface.tryApply(x,y,z);
                if (result != null) return result;
            }
            result = strata.tryApply(x,y,z);
            return result != null ? result : fallback.tryApply(x,y,z);
        }
    }

    private static RuleEvaluator linear(RuleEvaluator root) {
        if (!(root instanceof Shape shape) || shape.count() == 1) return root;
        Step[] steps = new Step[shape.count()];
        shape.emit(steps, 0);
        return new Linked(steps);
    }

    private interface Shape extends RuleEvaluator {
        int count();

        int emit(Step[] steps, int pc);
    }

    private record Guard(ConditionEvaluator test, RuleEvaluator followup, int count) implements Shape {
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
            return this.test.test() ? this.followup.tryApply(x, y, z) : null;
        }
    }

    private record Sequence(RuleEvaluator[] children, int end, int count) implements Shape {
        @Override
        public int emit(Step[] steps, int pc) {
            return emit(steps, pc, this.end);
        }

        private int emit(Step[] steps, int pc, int end) {
            for (int i = 0; i < end; i++) {
                RuleEvaluator child = this.children[i];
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

    private static void emitLeaf(Step[] steps, int pc, ConditionEvaluator test, RuleEvaluator rule) {
        steps[pc] = new Step(test, pc + 1, rule == NO_MATCH ? null : rule);
    }

    private record Step(ConditionEvaluator test, int onFalse, RuleEvaluator callback) {
    }

    private record Linked(Step[] steps) implements RuleEvaluator {
        @Override
        public BlockState tryApply(int x, int y, int z) {
            Step[] steps = this.steps;
            for (int pc = 0; pc < steps.length; ) {
                Step step = steps[pc];
                if (step.test != null && !step.test.test()) {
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
