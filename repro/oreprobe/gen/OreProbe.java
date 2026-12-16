package gen.oreprobe;

import com.mojang.serialization.MapCodec;
import gen.orehook.OreFeatureInvoker;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.feature.BlockReplacement;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.RandomBlockMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.RuleTest;
import net.minecraft.world.ticks.ProtoChunkTicks;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

public final class OreProbe {
    private static final LevelHeightAccessor HEIGHT = LevelHeightAccessor.create(-32, 64);
    private static final long SALT = 0x9E3779B97F4A7C15L;
    private static final Placement CORNERS = corners(26, false);
    private static final Placement SPARSE_ROW = corners(26, true);

    private final long worldSeed;
    private final PalettedContainerFactory palettes;
    private final ChunkGenerator generator;
    private final MessageDigest aggregate = sha();
    private int cases;

    private OreProbe(ServerLevel level) {
        worldSeed = level.getSeed();
        palettes = PalettedContainerFactory.create(level.registryAccess());
        generator = level.getChunkSource().getGenerator();
    }

    public static void run(ServerLevel level) {
        boolean sparse = java.util.Arrays.stream(OreFeature.class.getDeclaredMethods())
                .map(m -> m.getDeclaredAnnotation(MixinMerged.class))
                .anyMatch(m -> m != null && m.mixin().endsWith(".orecolumns.mixin.MixinOreFeature"));
        var probe = new OreProbe(level);
        System.out.println("ORE_PROBE START seed=" + probe.worldSeed + " orecolumns=" + sparse);
        probe.corpus();
        System.out.println("ORE_PROBE OK seed=" + probe.worldSeed + " cases=" + probe.cases
                + " sha256=" + HexFormat.of().formatHex(probe.aggregate.digest()));
        if ("1".equals(System.getenv("ORE_TIME"))) OreTiming.run(level, sparse);
    }

    private void corpus() {
        Placement edge = place(new BlockPos(-16, -16, -32));
        Placement clipped = place(new BlockPos(-17, -31, -1));
        for (int size : new int[]{1, 2, 8, 16, 33, 64}) {
            check("place-" + size, size, Filter.SOLID, edge, Special.NONE, -1);
            check("chance-" + size, size, Filter.CHANCE, clipped, Special.NONE, -1);
        }
        // Integer origins in place() can produce zero visits for the two smallest sizes.
        Placement dot = direct(-31.5, -31.5, -15.5, -15.5, -15.5, -15.5, -32, -16, 4);
        check("populated-1", 1, Filter.SOLID, dot, Special.NONE, 1);
        check("populated-2", 2, Filter.SOLID, dot, Special.NONE, 1);
        check("opposite-corners-26", 2, Filter.SOLID, CORNERS, Special.NONE, 2);
        check("gapped-row-26", 2, Filter.SOLID, SPARSE_ROW, Special.NONE, 2);
        check("width-fallback-27", 2, Filter.SOLID, corners(27, false), Special.NONE, 2);
        Result noColumns = check("empty-columns", 8, Filter.SOLID,
                direct(-31.5, -27.5, -47.5, -47.5, -47.5, -47.5, -32, -48, 10), Special.NONE, 0);
        require(noColumns.ensures == 0 && noColumns.draws > 0, "empty-column case did not exercise doPlace");
        Result empty = check("empty-targets", 2, Filter.EMPTY, CORNERS, Special.NONE, 0);
        require(empty.reads == 2 && empty.rules == 0, "empty-target case did not reach both candidates");
        Result chance = check("chance-controlled", 64, Filter.CHANCE,
                direct(-27.5, -10.5, -27.5, -27.5, -15.5, -15.5, -32, -32, 26), Special.NONE, -1);
        require(chance.denied > 0 && chance.ruleDraws > 0 && chance.matched > 0,
                "chance case missed a write denial, randomized target, or air-exposure check");
        check("throw-retry", 2, Filter.SOLID, CORNERS, Special.THROW_RETRY, 2);
        check("reenter", 2, Filter.SOLID, CORNERS, Special.REENTER, 4);
    }

    private Result check(String name, int size, Filter filter, Placement placement,
                         Special special, int expectedWrites) {
        long seed = worldSeed + SALT * ++cases;
        Result plain = new Trial(size, filter, special, seed, false).run(placement);
        Result dense = new Trial(size, filter, special, seed, true).run(placement);
        if (!plain.equals(dense)) {
            throw new AssertionError("ORE_PROBE MISMATCH case=" + name + " seed=" + seed
                    + " exact=" + plain + " dense=" + dense);
        }
        if (expectedWrites >= 0 && plain.writes != expectedWrites) {
            throw new AssertionError("ORE_PROBE coverage case=" + name + " expectedWrites=" + expectedWrites + " " + plain);
        }
        aggregate.update(plain.sha256.getBytes(StandardCharsets.US_ASCII));
        System.out.println("ORE_PROBE case=" + name + " size=" + size + " seed=" + seed + " " + plain);
        return plain;
    }

    private Placement place(BlockPos origin) {
        return (feature, level, rng) -> feature.place(level, generator, rng, origin);
    }

    private static Placement corners(int width, boolean oneRow) {
        // Size two samples at t=0 and t=1/2. Hit both grid edges without filling the gap.
        double x = -31.5, z = -47.5, step = width - 1;
        return direct(oneRow ? x + step : x, oneRow ? x + step : x + 2 * step,
                z, z + 2 * step, -15.5, -19.5, -32, -48, width);
    }

    private static Placement direct(double x0, double x1, double z0, double z1, double y0, double y1,
                                    int xStart, int zStart, int width) {
        return (feature, level, rng) -> ((OreFeatureInvoker) feature).oreprobe$invokeDoPlace(level, rng,
                x0, x1, z0, z1, y0, y1, xStart, zStart, width);
    }

    @FunctionalInterface
    private interface Placement {
        boolean place(OreFeature feature, WorldGenLevel level, RandomSource rng);
    }

    private enum Filter { SOLID, EMPTY, CHANCE }
    private enum Special { NONE, THROW_RETRY, REENTER }

    // The production exact-class guard keeps this unchanged inherited method on its dense path.
    private static final class DenseOreFeature extends OreFeature {
        DenseOreFeature(List<BlockReplacement> targets, int size, float airChance) {
            super(targets, size, airChance);
        }
    }

    private static final class ProbeAbort extends RuntimeException {}

    private final class Trial {
        private final Trace trace = new Trace();
        private final Filter filter;
        private final Special special;
        private final long seed;
        private final OreFeature feature;
        private final Fixture outer;
        private boolean triggered;

        Trial(int size, Filter filter, Special special, long seed, boolean dense) {
            this.filter = filter;
            this.special = special;
            this.seed = seed;
            var targets = switch (filter) {
                case EMPTY -> List.<BlockReplacement>of();
                case SOLID -> List.of(target(0, new BlockMatchTest(Blocks.STONE), Blocks.COPPER_ORE));
                case CHANCE -> List.of(
                        target(0, new RandomBlockMatchTest(Blocks.STONE, 0.41f), Blocks.COPPER_ORE),
                        target(1, new BlockMatchTest(Blocks.DEEPSLATE), Blocks.DEEPSLATE_COPPER_ORE),
                        target(2, new BlockMatchTest(Blocks.STONE), Blocks.IRON_ORE));
            };
            float airChance = filter == Filter.CHANCE ? 0.63f : 0.0f;
            feature = dense ? new DenseOreFeature(targets, size, airChance) : new OreFeature(targets, size, airChance);
            outer = new Fixture(palettes, trace, filter == Filter.CHANCE);
        }

        Result run(Placement placement) {
            trace.tag('S');
            trace.number(seed);
            var rng = random(seed);
            if (special == Special.THROW_RETRY) {
                try {
                    invoke(placement, outer, rng);
                    throw new AssertionError("ORE_PROBE deliberate rule exception was not thrown");
                } catch (ProbeAbort expected) {
                    require(expected.getSuppressed().length == 0 && outer.writes == 1,
                            "exception did not leave exactly one successful write with clean section release");
                    trace.tag('X');
                    trace.post(rng);
                }
                rng = random(seed); // Same feature and chunks; the first successful write remains.
            }
            boolean placed = invoke(placement, outer, rng);
            require(special == Special.NONE || triggered, "special callback was not exercised");
            int draws = rng.getCount();
            long post = trace.post(rng);
            return new Result(HexFormat.of().formatHex(trace.sha.digest()), placed, trace.ensures, trace.denied,
                    trace.reads, trace.rules, trace.matched, trace.ruleDraws, trace.writes, draws, post);
        }

        private boolean invoke(Placement placement, Fixture fixture, WorldgenRandom rng) {
            int before = fixture.writes;
            try {
                boolean placed = placement.place(feature, fixture.level, rng);
                require(placed == (fixture.writes != before), "return value disagrees with section writes");
                trace.tag(placed ? 'Y' : 'N');
                return placed;
            } finally {
                require(fixture.held == 0, "BulkSectionAccess did not release all acquired sections");
            }
        }

        private BlockReplacement target(int index, RuleTest vanilla, Block replacement) {
            return new BlockReplacement(new RuleTest() {
                @Override public boolean test(BlockState state, BlockPos pos, RandomSource random) {
                    trace.point('T', pos.getX(), pos.getY(), pos.getZ(), index);
                    int attempt = ++trace.rules;
                    if (special == Special.THROW_RETRY && attempt == 2) {
                        triggered = true;
                        throw new ProbeAbort();
                    }
                    if (special == Special.REENTER && attempt == 1) {
                        triggered = true;
                        reenter();
                    }
                    var rng = (WorldgenRandom) random;
                    int before = rng.getCount();
                    boolean matched = vanilla.test(state, pos, random);
                    int draws = rng.getCount() - before;
                    if (matched) trace.matched++;
                    trace.ruleDraws += draws;
                    trace.tag(matched ? 'M' : 'm');
                    trace.integer(draws);
                    return matched;
                }

                @Override public MapCodec<? extends RuleTest> codec() {
                    throw new UnsupportedOperationException("diagnostic target is never serialized");
                }
            }, replacement.defaultBlockState());
        }

        private void reenter() {
            require(outer.held > 0, "reentry did not occur while a section was held");
            trace.tag('I');
            var nested = new Fixture(palettes, trace, filter == Filter.CHANCE);
            var rng = random(seed ^ SALT);
            require(invoke(SPARSE_ROW, nested, rng) && nested.writes == 2, "nested placement missed its two corners");
            trace.post(rng);
            trace.tag('i');
        }
    }

    private static final class Fixture implements InvocationHandler {
        private final PalettedContainerFactory palettes;
        private final Trace trace;
        private final boolean patterned;
        private final Long2ObjectOpenHashMap<ProtoChunk> chunks = new Long2ObjectOpenHashMap<>();
        private final WorldGenLevel level;
        private int held, writes;

        Fixture(PalettedContainerFactory palettes, Trace trace, boolean patterned) {
            this.palettes = palettes;
            this.trace = trace;
            this.patterned = patterned;
            level = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                    new Class<?>[]{WorldGenLevel.class}, this);
        }

        @Override public Object invoke(Object proxy, Method method, Object[] args) {
            return switch (method.getName()) {
                case "getMinY" -> HEIGHT.getMinY();
                case "getMaxY" -> HEIGHT.getMaxY();
                case "getSectionIndex" -> HEIGHT.getSectionIndex((int) args[0]);
                case "getSectionsCount" -> HEIGHT.getSectionsCount();
                case "getChunk" -> {
                    require(args.length == 2, "unexpected getChunk overload");
                    yield chunk((int) args[0], (int) args[1]);
                }
                case "anyHeightMatches" -> {
                    int surface = HEIGHT.getMaxY() - (patterned ? 1 : 0);
                    boolean matches = (int) args[5] <= surface && surface <= (int) args[6];
                    trace.tag(matches ? 'H' : 'h');
                    yield matches;
                }
                case "ensureCanWrite" -> {
                    BlockPos p = (BlockPos) args[0];
                    int x = p.getX(), y = p.getY(), z = p.getZ();
                    boolean allow = HEIGHT.isInsideBuildHeight(y)
                            && (!patterned || ((x & 7) != 4 && ((x + 3 * y + z) & 7) != 0));
                    trace.ensures++;
                    if (!allow) trace.denied++;
                    trace.point('E', x, y, z, allow ? 1 : 0);
                    yield allow;
                }
                default -> throw new AssertionError("ORE_PROBE unexpected WorldGenLevel call: " + method);
            };
        }

        private ProtoChunk chunk(int x, int z) {
            long key = ChunkPos.pack(x, z);
            ProtoChunk existing = chunks.get(key);
            if (existing != null) return existing;
            var sections = new LevelChunkSection[HEIGHT.getSectionsCount()];
            for (int i = 0; i < sections.length; i++) {
                var states = new PalettedContainer<>(Blocks.STONE.defaultBlockState(), palettes.blockStatesStrategy());
                if (patterned) {
                    states.fillUnchecked(0, 0, 0, 2, 15, 15, Blocks.AIR.defaultBlockState());
                    states.fillUnchecked(3, 0, 0, 15, 15, 2, Blocks.DEEPSLATE.defaultBlockState());
                    states.fillUnchecked(0, 15, 0, 15, 15, 15, Blocks.AIR.defaultBlockState());
                }
                sections[i] = new Section(states, x << 4, HEIGHT.getSectionYFromSectionIndex(i) << 4, z << 4);
            }
            var chunk = new ProtoChunk(new ChunkPos(x, z), UpgradeData.EMPTY, sections,
                    new ProtoChunkTicks<>(), new ProtoChunkTicks<>(), HEIGHT, palettes, null);
            chunks.put(key, chunk);
            return chunk;
        }

        private final class Section extends LevelChunkSection {
            private final int bx, by, bz;
            private boolean acquired;

            Section(PalettedContainer<BlockState> states, int bx, int by, int bz) {
                super(states, palettes.createForBiomes());
                this.bx = bx;
                this.by = by;
                this.bz = bz;
            }

            @Override public void acquire() {
                require(!acquired, "reacquired a section still held by BulkSectionAccess");
                super.acquire();
                acquired = true;
                held++;
            }

            @Override public void release() {
                require(acquired, "released a section not held by BulkSectionAccess");
                super.release();
                acquired = false;
                held--;
            }

            @Override public BlockState getBlockState(int x, int y, int z) {
                BlockState state = super.getBlockState(x, y, z);
                trace.reads++;
                trace.point('R', bx + x, by + y, bz + z, Block.getId(state));
                return state;
            }

            @Override public BlockState setBlockState(int x, int y, int z, BlockState state, boolean lock) {
                BlockState before = super.setBlockState(x, y, z, state, lock);
                writes++;
                trace.writes++;
                trace.point('W', bx + x, by + y, bz + z, Block.getId(state));
                return before;
            }
        }
    }

    private static final class Trace {
        private final MessageDigest sha = sha();
        private int ensures, denied, reads, rules, matched, ruleDraws, writes;

        void tag(int tag) { sha.update((byte) tag); }

        void integer(int value) {
            tag(value >>> 24);
            tag(value >>> 16);
            tag(value >>> 8);
            tag(value);
        }

        void number(long value) {
            integer((int) (value >>> 32));
            integer((int) value);
        }

        void point(int event, int x, int y, int z, int detail) {
            tag(event);
            integer(x);
            integer(y);
            integer(z);
            integer(detail);
        }

        long post(WorldgenRandom rng) {
            tag('P');
            integer(rng.getCount());
            long value = rng.nextLong();
            number(value);
            return value;
        }
    }

    private record Result(String sha256, boolean placed, int ensures, int denied, int reads, int rules,
                          int matched, int ruleDraws, int writes, int draws, long post) {}

    private static WorldgenRandom random(long seed) {
        return new WorldgenRandom(new XoroshiroRandomSource(seed));
    }

    private static MessageDigest sha() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    private static void require(boolean invariant, String description) {
        if (!invariant) throw new AssertionError("ORE_PROBE " + description);
    }
}
