import com.ishland.c2me.opts.worldgen.vanilla.common.surface.OreWitness;
import com.ishland.c2me.opts.worldgen.vanilla.common.surface.ScalarSurfaceTests.VerticalBand;
import com.ishland.c2me.opts.worldgen.vanilla.common.surface.SurfaceProgram;
import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.condition.ConditionEvaluator;
import net.minecraft.world.level.levelgen.material.condition.MaterialCondition;
import net.minecraft.world.level.levelgen.material.rule.BlockRule;
import net.minecraft.world.level.levelgen.material.rule.ConditionRule;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import net.minecraft.world.level.levelgen.material.rule.SequenceRule;

public final class SurfaceCases {
    private static final DensityVolume VOLUME = new DensityVolume(1, 24, 1, 0, -12, 0);

    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        inactive();
        for (boolean hasCaves : new boolean[]{false, true}) {
            heights(hasCaves, false);
            heights(hasCaves, true);
        }
        System.out.println("surface compile-effect and height comparisons passed");
    }

    private static MaterialRuleContext context() {
        return new MaterialRuleContext(null, null, VOLUME, null, null, null);
    }

    private static void inactive() {
        var trace = new ArrayList<String>();
        var ctx = context();
        MaterialCondition customCondition = new MaterialCondition() {
            public MapCodec<? extends MaterialCondition> codec() { throw new UnsupportedOperationException(); }
            public ConditionEvaluator compile(MaterialRuleContext context) {
                trace.add("condition compile");
                return () -> { throw new AssertionError("tested an inactive condition"); };
            }
        };
        MaterialRule graph = new SequenceRule(List.of(
                new BlockRule(Blocks.STONE.defaultBlockState()),
                new MaterialRule.HolderHolder(Holder.direct(new ConditionRule(customCondition,
                        opaque(trace, "guarded compile")))),
                new SequenceRule(new ArrayList<>(List.of(opaque(trace, "foreign sequence compile")))),
                opaque(trace, "final compile")));
        graph.compile(ctx);
        var expected = List.copyOf(trace);
        if (!expected.equals(List.of("condition compile", "guarded compile", "foreign sequence compile", "final compile"))) {
            throw new AssertionError(expected);
        }
        trace.clear();
        if (SurfaceProgram.compileInactive(graph, ctx).tryApply(0, 0, 0) != null || !expected.equals(trace)) {
            throw new AssertionError("inactive compile changed effects: " + trace);
        }
    }

    private static MaterialRule opaque(List<String> trace, String compile) {
        return new MaterialRule() {
            public MapCodec<? extends MaterialRule> codec() { throw new UnsupportedOperationException(); }
            public RuleEvaluator compile(MaterialRuleContext context) {
                trace.add(compile);
                return (x, y, z) -> { throw new AssertionError("evaluated an inactive material rule"); };
            }
        };
    }

    private static void heights(boolean hasCaves, boolean opaqueFallback) {
        var trace = new ArrayList<String>();
        var ctx = context();
        OreWitness first = new OreWitness(ctx, VOLUME, new long[]{-1L, -1L}, (x, y, z) -> {
            trace.add("first ore");
            return ctx.blockY() == -2 ? Blocks.COPPER_ORE.defaultBlockState() : null;
        });
        OreWitness second = new OreWitness(ctx, VOLUME, new long[]{-1L, -1L}, (x, y, z) -> {
            trace.add("second ore");
            return ctx.blockY() == 1 ? Blocks.IRON_ORE.defaultBlockState() : null;
        });
        RuleEvaluator layer = SurfaceProgram.conditional(new VerticalBand(ctx, -8, -5, () -> {
            trace.add("foundation draw");
            return ctx.blockY() == -7;
        }), new BlockRule(Blocks.BEDROCK.defaultBlockState()));
        RuleEvaluator surface = SurfaceProgram.conditional(() -> {
            trace.add("preliminary surface");
            return ctx.blockY() >= 4;
        }, (x, y, z) -> {
            trace.add("surface");
            if (ctx.blockY() == 5) ctx.updateY(1, 1, Integer.MIN_VALUE, -1);
            return ctx.blockY() == 6 ? Blocks.DIRT.defaultBlockState() : null;
        });
        RuleEvaluator gradient = SurfaceProgram.conditional(new VerticalBand(ctx, 0, 4, () -> {
            trace.add("strata draw");
            return ctx.blockY() == 2;
        }), new BlockRule(Blocks.DEEPSLATE.defaultBlockState()));
        RuleEvaluator strata = !hasCaves ? gradient : sequence(SurfaceProgram.conditional(() -> {
            trace.add("caves condition");
            return ctx.blockY() == 2 || ctx.blockY() == 3;
        }, (x, y, z) -> {
            trace.add("caves");
            if (ctx.blockY() == 2) return Blocks.CALCITE.defaultBlockState();
            ctx.updateY(1, 1, Integer.MIN_VALUE, 8);
            return null;
        }), gradient);
        RuleEvaluator fallback = opaqueFallback ? (x, y, z) -> {
            trace.add("foreign fallback");
            return y % 2 == 0 ? Blocks.GRAVEL.defaultBlockState() : null;
        } : new BlockRule(Blocks.STONE.defaultBlockState());
        RuleEvaluator reference = sequence(layer, first, second, surface, strata, fallback);
        RuleEvaluator linked = SurfaceProgram.link(reference);
        for (int y = -14; y <= 13; y++) {
            ctx.updateY(1, 1, Integer.MIN_VALUE, y);
            BlockState expected = reference.tryApply(0, y + 1, 0);
            var expectedTrace = List.copyOf(trace);
            trace.clear();
            ctx.updateY(1, 1, Integer.MIN_VALUE, y);
            if (linked.tryApply(0, y + 1, 0) != expected || !trace.equals(expectedTrace)) {
                throw new AssertionError("strata/caves=" + hasCaves + ", foreign fallback=" + opaqueFallback
                        + ", y=" + y + ": " + trace + " != " + expectedTrace);
            }
            trace.clear();
        }
    }

    private static RuleEvaluator sequence(RuleEvaluator... children) {
        return SurfaceProgram.sequence(children, (x, y, z) -> { throw new AssertionError("null fixture rule"); });
    }
}
