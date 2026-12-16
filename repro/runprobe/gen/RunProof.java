package gen.runprobe;

import com.mojang.serialization.MapCodec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.placement.OrePlacements;
import net.minecraft.data.worldgen.placement.VegetationPlacements;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import net.minecraft.world.level.levelgen.feature.SimpleBlockFeature;
import net.minecraft.world.level.levelgen.placement.BiomeFilter;
import net.minecraft.world.level.levelgen.placement.CountPlacement;
import net.minecraft.world.level.levelgen.placement.FeaturePlacer;
import net.minecraft.world.level.levelgen.placement.FixedPlacement;
import net.minecraft.world.level.levelgen.placement.InSquarePlacement;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementFilter;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import net.minecraft.world.level.levelgen.placement.RandomChancePlacement;
import net.minecraft.world.level.levelgen.placement.RepeatingPlacement;

public final class RunProof {
    private static final int TRIALS = 12;
    private static final int WARMUP = 4096;
    private static final int REPS = 2048;
    private static final int ROUNDS = 6;
    private static final ThreadLocal<Capture> REGISTRY_CAPTURE = new ThreadLocal<>();
    private static final RuntimeException DELIBERATE = new IllegalArgumentException("runprobe deliberate failure");
    private static final String NO_BIOME_MESSAGE =
            "Tried to biome check an unregistered feature, or a feature that should not restrict the biome";

    private final WorldGenRegion level;
    private final ChunkGenerator generator;
    private final BlockPos origin;
    private final FeaturePlacer sharedPlacer;
    private final MessageDigest summary = sha256();
    private int cases;

    private RunProof(WorldGenRegion level, ChunkGenerator generator) {
        this.level = level;
        this.generator = placementGenerator(generator);
        var center = level.getCenter();
        this.origin = new BlockPos(center.getMinBlockX(), 16 * level.getMinSectionY(), center.getMinBlockZ());
        this.sharedPlacer = new FeaturePlacer(level, this.generator);
    }

    private static ChunkGenerator placementGenerator(ChunkGenerator generator) {
        if (!(generator instanceof FlatLevelSource flat) || !flat.settings().getBiome().is(Biomes.PLAINS)) {
            return generator;
        }
        // Keep the actual region undecorated across runs. Only the probe's vanilla generator copy
        // exposes the biome's placed features, so the real BiomeFilter still runs.
        var settings = flat.settings();
        var copy = settings.withBiomeAndLayers(settings.getLayersInfo(), settings.structureOverrides(),
                settings.getBiome());
        copy.setDecoration();
        return new FlatLevelSource(copy);
    }

    public static void run(WorldGenRegion level, ChunkGenerator generator) {
        new RunProof(level, generator).run();
    }

    public static Boolean recordRegistryTerminal(Feature feature, WorldGenLevel level, ChunkGenerator generator,
                                                 RandomSource random, BlockPos pos) {
        var capture = REGISTRY_CAPTURE.get();
        return capture == null ? null : capture.terminal(feature, level, generator, random, pos);
    }

    private void run() {
        shape("empty", true, capture -> List.of());
        shape("zero_head", false, capture -> List.of(count(0), new ObservingFilter(capture)));
        shape("zero_inner", false, capture -> List.of(count(4), count(1), count(0), new ObservingFilter(capture)));
        shape("singletons", true, capture -> List.of(count(1), count(1), new ObservingFilter(capture), count(1)));
        shape("terminal_repeat", false, capture -> List.of(count(7)));
        shape("nested_counts", true, capture -> List.of(count(3), CountPlacement.of(new RecordedCount(capture)),
                count(1), InSquarePlacement.spread(), new ObservingFilter(capture), count(2), count(1), count(3)));
        shape("mixed_fanout", true, capture -> {
            var a = origin.offset(1, 0, 1);
            var sameCoordinates = new BlockPos(a.getX(), a.getY(), a.getZ());
            return List.of(count(2), FixedPlacement.of(a, a, sameCoordinates, origin.offset(3, 1, 3),
                            origin.offset(5, 0, 4), origin.offset(16, 0, 0)),
                    new FanoutFilter(capture), count(1), new RandomChancePlacement(0.625F), count(2));
        });
        shape("overridden_repeat", true, capture -> List.of(count(2), new OverriddenRepeat(capture),
                count(1), count(2), new ObservingFilter(capture)));
        shape("mutable_origin", false, true, Fault.NONE, capture -> List.of(count(2), count(1), count(3)));
        shape("mutable_last_fanout", false, true, Fault.NONE,
                capture -> List.of(count(2), count(1), new BufferedFilter(capture)));
        shape("biome_context_exception", false, false, Fault.NO_BIOME,
                capture -> List.of(count(2), BiomeFilter.biome(), count(1)));
        shape("modifier_exception_reuse", false, false, Fault.MODIFIER,
                capture -> List.of(count(3), new BufferedFilter(capture), count(1), count(2)));
        shape("terminal_exception_reuse", false, false, Fault.TERMINAL,
                capture -> List.of(count(3), count(1), count(2)));
        for (boolean forward : new boolean[]{false, true}) {
            String prefix = forward ? "forwarded_" : "";
            proveReentry(prefix + "pending_count_reentry", false, false, forward);
            proveReentry(prefix + "pending_count_reentry_exception_reuse", false, true, forward);
            proveReentry(prefix + "count_provider_reentry", true, false, forward);
        }
        proveRetainedConsumer();

        var registered = List.of(
                registered(VegetationPlacements.PATCH_GRASS_PLAIN, SimpleBlockFeature.class),
                registered(OrePlacements.ORE_COAL_UPPER, OreFeature.class),
                registered(OrePlacements.ORE_DIAMOND, OreFeature.class));
        for (var entry : registered) proveRegistry(entry);
        System.out.printf(Locale.ROOT, "RUN_PROOF case=all cases=%d seed=%d sha256=%s%n",
                cases, level.getSeed(), HexFormat.of().formatHex(summary.digest()));
        if ("1".equals(System.getenv("RUN_LAYOUT"))) {
            try {
                for (var field : FeaturePlacer.class.getDeclaredFields()) {
                    if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                    field.setAccessible(true);
                    var value = field.get(sharedPlacer);
                    System.out.println("RUN_LAYOUT " + field.getName() + " = " +
                            (value == null ? "null" : value.getClass().getName()));
                }
                System.out.println("RUN_LAYOUT placements=" + registered.getFirst().placed.placement().getClass());
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        }
        if ("1".equals(System.getenv("RUN_TIME"))) {
            for (var entry : registered) timeRegistry(entry);
        }
    }

    private void shape(String name, boolean biome, Function<Capture, List<PlacementModifier>> modifiers) {
        shape(name, biome, false, Fault.NONE, modifiers);
    }

    private void shape(String name, boolean biome, boolean mutable, Fault fault,
                       Function<Capture, List<PlacementModifier>> modifiers) {
        var capture = new Capture(true, biome, mutable);
        capture.bind(name, new PlacedFeature(Holder.direct(capture), modifiers.apply(capture)));
        for (int i = 0; i < TRIALS; i++) {
            var placer = fault == Fault.NONE ? sharedPlacer : new FeaturePlacer(level, generator);
            var start = mutable ? new BlockPos.MutableBlockPos(origin.getX(), origin.getY(), origin.getZ()) : origin;
            capture.references.clear();
            capture.prove(placer, start, seed(2 * i), fault);
            if (fault == Fault.MODIFIER || fault == Fault.TERMINAL) {
                // Vanilla's placer may still hold pending work after a callback throws.
                capture.prove(placer, start, seed(2 * i + 1), Fault.NONE);
            }
        }
        report(capture);
    }

    private void proveReentry(String name, boolean fromCount, boolean shortInner, boolean forward) {
        var capture = new Capture(true, true, false);
        Holder<Feature> otherTerminal = Holder.direct(new OtherTerminal(capture));
        var inner = new PlacedFeature(otherTerminal, shortInner
                ? List.of(new TracingPass(capture, Hook.INNER_HEAD))
                : List.of(new TracingPass(capture, Hook.INNER_HEAD), count(2),
                        new TracingPass(capture, Hook.INNER_PENDING), new TracingPass(capture, Hook.INNER_TAIL)));
        var reentry = new Reentry(capture, inner, origin.offset(8, 2, 8), shortInner);
        var root = FixedPlacement.of(origin, origin.offset(4, 1, 1));
        var hook = fromCount ? CountPlacement.of(new HookedCount(capture, reentry::enter, 2, 3))
                : new ReenteringFilter(capture, reentry, forward);
        var tail = new TracingPass(capture, Hook.OUTER_TAIL);
        var outer = new PlacedFeature(Holder.direct(capture), forward
                ? List.of(root, count(4), count(1), hook, tail)
                : List.of(root, count(4), hook, tail));
        var reuse = new PlacedFeature(otherTerminal, List.of(count(1),
                new TracingPass(capture, Hook.REUSE_HEAD), new TracingPass(capture, Hook.REUSE_PENDING),
                new TracingPass(capture, Hook.REUSE_TAIL)));
        var reuseStart = origin.offset(12, 3, 12);
        capture.bind(name, outer);
        capture.includeChain(inner);
        capture.includeChain(reuse);
        Predicate<RuntimeException> propagated = shortInner ? e -> e == reentry.failure : null;
        for (int i = 0; i < TRIALS; i++) {
            var placer = new FeaturePlacer(level, generator);
            reentry.prepare(placer, seed(4 * i + 1));
            capture.references.clear();
            capture.prove(placer, outer, true, origin, seed(4 * i), Fault.NONE, propagated);
            if (!reentry.entered) throw new AssertionError("Reentry did not run: " + name);
            capture.prove(placer, reuse, true, reuseStart, seed(4 * i + 2), Fault.NONE, null);
        }
        report(capture);
    }

    private void proveRetainedConsumer() {
        var capture = new Capture(true, false, false);
        var retainer = new RetainingFilter(capture);
        var acquire = new PlacedFeature(Holder.direct(capture), List.of(retainer));
        var tail = new TracingPass(capture, Hook.REUSE_TAIL);
        var prefilled = new PlacedFeature(Holder.direct(capture), List.of(count(2), tail));
        var duringSample = origin.offset(7, 3, 7);
        // Even a zero count must forward output added by the old consumer during sampling.
        var late = new PlacedFeature(Holder.direct(capture), List.of(
                CountPlacement.of(new HookedCount(capture, () -> retainer.feed(duringSample), 0, 0)), tail));
        var first = origin.offset(5, 1, 5);
        var second = origin.offset(6, 2, 6);
        capture.bind("retained_consumer_count_reuse", acquire);
        capture.includeChain(prefilled);
        capture.includeChain(late);
        for (int i = 0; i < TRIALS; i++) {
            var placer = new FeaturePlacer(level, generator);
            capture.references.clear();
            capture.prove(placer, origin, seed(4 * i), Fault.NONE);
            retainer.feed(first);
            retainer.feed(second);
            capture.prove(placer, prefilled, false, origin, seed(4 * i + 1), Fault.NONE, null);
            capture.prove(placer, late, false, origin, seed(4 * i + 2), Fault.NONE, null);
            capture.prove(placer, prefilled, false, origin, seed(4 * i + 3), Fault.NONE, null);
        }
        report(capture);
    }

    private Registered registered(ResourceKey<PlacedFeature> key, Class<? extends Feature> terminalType) {
        var placed = level.registryAccess().lookupOrThrow(Registries.PLACED_FEATURE).getOrThrow(key).value();
        var feature = placed.feature().value();
        if (feature.getClass() != terminalType) {
            throw new IllegalStateException("No safe runprobe terminal hook for " + key + ": " + feature.getClass());
        }
        return new Registered(key.identifier().toString(), placed);
    }

    private void proveRegistry(Registered entry) {
        var capture = new Capture(true, true, false);
        capture.bind(entry.name, entry.placed);
        REGISTRY_CAPTURE.set(capture);
        try {
            for (int i = 0; i < TRIALS; i++) {
                capture.references.clear();
                capture.prove(sharedPlacer, origin, seed(2 * i), Fault.NONE);
            }
        } finally {
            REGISTRY_CAPTURE.remove();
        }
        report(capture);
        if (capture.terminals == 0) {
            throw new IllegalStateException("No terminal calls for " + entry.name
                    + "; run in fresh flat plains with features=false and lakes=false");
        }
    }

    private void timeRegistry(Registered entry) {
        var capture = new Capture(false, true, false);
        capture.bind(entry.name, entry.placed);
        var placer = new FeaturePlacer(level, generator);
        var random = new WorldgenRandom(new XoroshiroRandomSource(0L));
        REGISTRY_CAPTURE.set(capture);
        try {
            long warmup = timedPass(capture, placer, random, 0, WARMUP);
            for (int round = 0; round < ROUNDS; round++) {
                long start = System.nanoTime();
                long checksum = timedPass(capture, placer, random, WARMUP + round * REPS, REPS);
                long elapsed = System.nanoTime() - start;
                System.out.printf(Locale.ROOT,
                        "RUN_TIME case=%s round=%d invocations=%d ns=%d checksum=%016x warmup=%016x%n",
                        entry.name, round + 1, REPS, elapsed, checksum, warmup);
            }
        } finally {
            REGISTRY_CAPTURE.remove();
        }
    }

    private long timedPass(Capture capture, FeaturePlacer placer, WorldgenRandom random, int start, int count) {
        capture.checksum = 0;
        for (int i = 0; i < count; i++) {
            random.setSeed(seed(start + i));
            capture.runTerminals = 0;
            boolean placed = placer.placeWithBiomeCheck(capture.placed, random, origin);
            capture.consume(random.nextLong() ^ (placed ? 1L : 0L));
        }
        return capture.checksum;
    }

    private void report(Capture capture) {
        byte[] hash = capture.digest.digest();
        summary.update(hash);
        cases++;
        System.out.printf(Locale.ROOT,
                "RUN_PROOF case=%s chain=%s invocations=%d terminals=%d callbacks=%d emits=%d placed=%d throws=%d rngCalls=%d sha256=%s%n",
                capture.name, capture.chain, capture.invocations, capture.terminals, capture.callbacks,
                capture.emits, capture.successes, capture.exceptions, capture.rngCalls, HexFormat.of().formatHex(hash));
    }

    private static CountPlacement count(int n) {
        return CountPlacement.of(n);
    }

    private static long seed(int i) {
        return 0x6a09e667f3bcc909L + i * 0x9e3779b97f4a7c15L;
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    private enum Fault { NONE, NO_BIOME, MODIFIER, TERMINAL }
    private enum Event { START, TERMINAL, RETURN, THROW, END, SAMPLE, CALLBACK, EMIT }
    private enum Hook {
        OBSERVE, FANOUT, BUFFER, REPEAT_COUNT, REPEAT_MODIFY,
        REENTER, INNER_HEAD, INNER_PENDING, INNER_TAIL, OUTER_TAIL, REUSE_HEAD, REUSE_PENDING, REUSE_TAIL, RETAIN
    }
    private record Registered(String name, PlacedFeature placed) {}

    private final class Capture implements Feature {
        private final MessageDigest digest;
        private final byte[] bytes;
        private final IdentityHashMap<BlockPos, Integer> references;
        private final boolean withBiome;
        private final boolean mutate;
        private String name;
        private String chain;
        private PlacedFeature placed;
        private PlacedFeature expectedTopFeature;
        private Feature expectedFeature;
        private WorldgenRandom expectedRandom;
        private Fault fault = Fault.NONE;
        private int invocations;
        private int terminals;
        private int runTerminals;
        private int callbacks;
        private int emits;
        private int successes;
        private int exceptions;
        private long rngCalls;
        private long checksum;

        Capture(boolean proof, boolean withBiome, boolean mutate) {
            this.digest = proof ? sha256() : null;
            this.bytes = proof ? new byte[Long.BYTES] : null;
            this.references = proof ? new IdentityHashMap<>() : null;
            this.withBiome = withBiome;
            this.mutate = mutate;
        }

        void bind(String name, PlacedFeature placed) {
            this.name = name;
            this.placed = placed;
            if (digest != null) {
                chain = describeChain(placed);
                text(name);
                text(chain);
                number(withBiome ? 1 : 0);
            }
        }

        private static String describeChain(PlacedFeature placed) {
            return placed.placement().isEmpty() ? "-" : placed.placement().stream()
                    .map(modifier -> modifier.getClass().getSimpleName()).collect(Collectors.joining(","));
        }

        void includeChain(PlacedFeature target) {
            String description = describeChain(target);
            chain += "/" + description;
            text(description);
        }

        void prove(FeaturePlacer placer, BlockPos start, long seed, Fault fault) {
            prove(placer, placed, withBiome, start, seed, fault, null);
        }

        RuntimeException prove(FeaturePlacer placer, PlacedFeature target, boolean biome, BlockPos start, long seed,
                               Fault fault, Predicate<RuntimeException> expected) {
            var previousRandom = expectedRandom;
            var previousFeature = expectedFeature;
            var previousTopFeature = expectedTopFeature;
            var previousFault = this.fault;
            int previousRunTerminals = runTerminals;
            var random = new WorldgenRandom(new XoroshiroRandomSource(seed));
            this.expectedRandom = random;
            this.expectedFeature = target.feature().value();
            this.expectedTopFeature = biome ? target : null;
            this.fault = fault;
            this.runTerminals = 0;

            try {
                invocations++;
                event(Event.START);
                number(seed);
                number(fault.ordinal());
                position(start);
                RuntimeException thrown = null;
                try {
                    boolean ok = biome ? placer.placeWithBiomeCheck(target, random, start)
                            : placer.place(target, random, start);
                    if (expected != null) throw new AssertionError("Expected placement exception: " + name);
                    successes += ok ? 1 : 0;
                    event(Event.RETURN);
                    number(ok ? 1 : 0);
                } catch (RuntimeException e) {
                    boolean deliberate = (fault == Fault.MODIFIER || fault == Fault.TERMINAL) && e == DELIBERATE;
                    boolean noBiome = fault == Fault.NO_BIOME && e.getClass() == IllegalStateException.class
                            && NO_BIOME_MESSAGE.equals(e.getMessage());
                    boolean expectedReentry = expected != null && expected.test(e);
                    if (!deliberate && !noBiome && !expectedReentry) throw e;
                    thrown = e;
                    exceptions++;
                    event(Event.THROW);
                    text(e.getClass().getName());
                    text(e.getMessage());
                    number(expectedReentry ? 2 : deliberate ? 1 : 0);
                }
                int draws = random.getCount();
                rngCalls += draws;
                event(Event.END);
                number(runTerminals);
                position(start);
                number(draws);
                number(random.nextLong());
                number(random.nextLong());
                return thrown;
            } finally {
                this.expectedRandom = previousRandom;
                this.expectedFeature = previousFeature;
                this.expectedTopFeature = previousTopFeature;
                this.fault = previousFault;
                this.runTerminals = previousRunTerminals;
            }
        }

        @Override
        public MapCodec<? extends Feature> codec() {
            return MapCodec.unit(this);
        }

        @Override
        public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos) {
            return terminal(this, level, generator, random, pos);
        }

        boolean terminal(Feature feature, WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos) {
            int call = ++runTerminals;
            int roll = random.nextInt(97);
            long draw = (roll & 1) == 0 ? random.nextLong() : random.nextInt(257);
            boolean ok = call == 2 || (roll & 7) == 3;
            if (digest == null) {
                consume(pos.asLong() ^ draw ^ roll);
                return ok;
            }

            terminals++;
            boolean raises = fault == Fault.TERMINAL && call == 2;
            event(Event.TERMINAL);
            position(pos);
            number(feature == expectedFeature ? 1 : 0);
            number(level == RunProof.this.level ? 1 : 0);
            number(generator == RunProof.this.generator ? 1 : 0);
            number(random == expectedRandom ? 1 : 0);
            number(roll);
            number(draw);
            number(raises ? -1 : ok ? 1 : 0);
            if (mutate && pos instanceof BlockPos.MutableBlockPos m) m.move(1, 1, -1);
            if (raises) throw DELIBERATE;
            return ok;
        }

        void consume(long value) {
            checksum = Long.rotateLeft(checksum, 9) ^ value;
        }

        void sample(RandomSource random, int value) {
            callbacks++;
            event(Event.SAMPLE);
            number(random == expectedRandom ? 1 : 0);
            number(value);
        }

        void callback(Hook hook, PlacementContext context, RandomSource random, BlockPos pos, int value) {
            callbacks++;
            event(Event.CALLBACK);
            number(hook.ordinal());
            position(pos);
            number(value);
            number(random == expectedRandom ? 1 : 0);
            if (context != null) {
                number(context.level() == level ? 1 : 0);
                number(context.generator() == generator ? 1 : 0);
                number(context.topFeature().orElse(null) == expectedTopFeature ? 1 : 0);
            }
        }

        void emit(Hook hook, BlockPos pos, Consumer<BlockPos> out) {
            emits++;
            event(Event.EMIT);
            number(hook.ordinal());
            position(pos);
            out.accept(pos);
        }

        private void event(Event event) {
            digest.update((byte) event.ordinal());
        }

        private void position(BlockPos pos) {
            number(references.computeIfAbsent(pos, ignored -> references.size()));
            number(pos.getX());
            number(pos.getY());
            number(pos.getZ());
            number(pos instanceof BlockPos.MutableBlockPos ? 1 : 0);
        }

        private void text(String text) {
            byte[] data = text.getBytes(StandardCharsets.UTF_8);
            number(data.length);
            digest.update(data);
        }

        private void number(long value) {
            for (int i = bytes.length - 1; i >= 0; i--, value >>>= 8) bytes[i] = (byte) value;
            digest.update(bytes);
        }
    }

    private static final class Reentry {
        private final Capture capture;
        private final PlacedFeature inner;
        private final BlockPos start;
        private final Predicate<RuntimeException> expected;
        private FeaturePlacer placer;
        private long seed;
        private boolean entered;
        private RuntimeException failure;

        Reentry(Capture capture, PlacedFeature inner, BlockPos start, boolean shortInner) {
            this.capture = capture;
            this.inner = inner;
            this.start = start;
            // The singleton inner chain processes both buffered positions, then pops outer index 2.
            this.expected = shortInner ? e -> capture.runTerminals == 2
                    && e.getClass() == IndexOutOfBoundsException.class
                    && "Index: 2 Size: 1".equals(e.getMessage()) : null;
        }

        void prepare(FeaturePlacer placer, long seed) {
            this.placer = placer;
            this.seed = seed;
            this.entered = false;
            this.failure = null;
        }

        void enter() {
            if (entered) return;
            entered = true;
            failure = capture.prove(placer, inner, false, start, seed, Fault.NONE, expected);
            if (failure != null) throw failure;
        }
    }

    private record OtherTerminal(Capture capture) implements Feature {
        @Override public MapCodec<? extends Feature> codec() { return MapCodec.unit(this); }

        @Override public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos) {
            return capture.terminal(this, level, generator, random, pos);
        }
    }

    private record HookedCount(Capture capture, Runnable hook, int minInclusive, int maxInclusive) implements IntProvider {
        @Override public int sample(RandomSource random) {
            capture.sample(random, random.nextInt(41));
            hook.run();
            int value = minInclusive == maxInclusive ? minInclusive : minInclusive
                    + random.nextInt(maxInclusive - minInclusive + 1);
            capture.sample(random, value);
            return value;
        }

        @Override public MapCodec<? extends IntProvider> codec() { return MapCodec.unit(this); }
    }

    private record RecordedCount(Capture capture) implements IntProvider {
        private static final UniformInt COUNTS = UniformInt.of(0, 4);
        @Override public int sample(RandomSource random) {
            int value = COUNTS.sample(random);
            capture.sample(random, value);
            return value;
        }
        @Override public int minInclusive() { return COUNTS.minInclusive(); }
        @Override public int maxInclusive() { return COUNTS.maxInclusive(); }
        @Override public MapCodec<? extends IntProvider> codec() { return MapCodec.unit(this); }
    }

    private interface ProofFilter extends PlacementFilter {
        @Override default MapCodec<? extends PlacementFilter> codec() { return MapCodec.unit(this); }
    }

    private record TracingPass(Capture capture, Hook hook) implements ProofFilter {
        @Override public boolean shouldPlace(PlacementContext context, RandomSource random, BlockPos pos) {
            capture.callback(hook, context, random, pos, random.nextInt(31));
            return true;
        }
    }

    private record ReenteringFilter(Capture capture, Reentry reentry, boolean forward) implements ProofFilter {
        @Override public boolean shouldPlace(PlacementContext context, RandomSource random, BlockPos pos) { return true; }

        @Override public void modify(PlacementContext context, RandomSource random, BlockPos pos, Consumer<BlockPos> out) {
            if (forward && !reentry.entered && "1".equals(System.getenv("RUN_EXPECT_FORWARD"))) {
                if (!StackWalker.getInstance().walk(trace -> trace.anyMatch(frame ->
                        frame.getClassName().equals(FeaturePlacer.class.getName()) && frame.getMethodName().endsWith("$continueChain")))) {
                    throw new AssertionError("Reentry did not exercise the forward path");
                }
            }
            capture.callback(Hook.REENTER, context, random, pos, random.nextInt(17));
            capture.emit(Hook.REENTER, pos.offset(1, 1, 0), out);
            reentry.enter();
            capture.emit(Hook.REENTER, pos.offset(2, 2, 0), out);
        }
    }

    private static final class RetainingFilter implements ProofFilter {
        private final Capture capture;
        private Consumer<BlockPos> retained;

        RetainingFilter(Capture capture) {
            this.capture = capture;
        }

        @Override public boolean shouldPlace(PlacementContext context, RandomSource random, BlockPos pos) { return true; }

        @Override public void modify(PlacementContext context, RandomSource random, BlockPos pos, Consumer<BlockPos> out) {
            capture.callback(Hook.RETAIN, context, random, pos, random.nextInt(13));
            retained = out;
            feed(pos);
        }

        void feed(BlockPos pos) {
            capture.emit(Hook.RETAIN, pos, retained);
        }
    }

    private record ObservingFilter(Capture capture) implements ProofFilter {
        @Override public boolean shouldPlace(PlacementContext context, RandomSource random, BlockPos pos) {
            int roll = random.nextInt(7);
            capture.callback(Hook.OBSERVE, context, random, pos, roll);
            return roll != 0;
        }
    }

    private record FanoutFilter(Capture capture) implements ProofFilter {
        @Override public boolean shouldPlace(PlacementContext context, RandomSource random, BlockPos pos) {
            return (pos.getX() & 15) != 3;
        }

        @Override public void modify(PlacementContext context, RandomSource random, BlockPos pos, Consumer<BlockPos> out) {
            boolean pass = shouldPlace(context, random, pos);
            capture.callback(Hook.FANOUT, context, random, pos, pass ? 1 : 0);
            if (!pass) return;
            capture.emit(Hook.FANOUT, pos, out);
            capture.emit(Hook.FANOUT, pos.offset(1, 2, 1), out);
            capture.emit(Hook.FANOUT, pos, out);
        }
    }

    private record BufferedFilter(Capture capture) implements ProofFilter {
        @Override public boolean shouldPlace(PlacementContext context, RandomSource random, BlockPos pos) { return true; }

        @Override public void modify(PlacementContext context, RandomSource random, BlockPos pos, Consumer<BlockPos> out) {
            int roll = random.nextInt(5);
            capture.callback(Hook.BUFFER, context, random, pos, roll);
            var p = new BlockPos.MutableBlockPos(pos.getX() + roll, pos.getY(), pos.getZ());
            capture.emit(Hook.BUFFER, p, out);
            if (capture.fault == Fault.MODIFIER) throw DELIBERATE;
            p.move(1, 2, 0);
            capture.emit(Hook.BUFFER, p.immutable(), out);
            p.move(0, 1, 0);
            capture.emit(Hook.BUFFER, p, out);
        }
    }

    private record OverriddenRepeat(Capture capture) implements RepeatingPlacement {
        @Override public int count(RandomSource random, BlockPos pos) {
            int count = 1 + random.nextInt(3);
            capture.callback(Hook.REPEAT_COUNT, null, random, pos, count);
            return count;
        }

        @Override public void modify(PlacementContext context, RandomSource random, BlockPos pos, Consumer<BlockPos> out) {
            int offset = 1 + random.nextInt(4);
            capture.callback(Hook.REPEAT_MODIFY, context, random, pos, offset);
            capture.emit(Hook.REPEAT_MODIFY, pos.offset(offset, 1, 0), out);
            capture.emit(Hook.REPEAT_MODIFY, pos, out);
        }

        @Override public MapCodec<? extends RepeatingPlacement> codec() { return MapCodec.unit(this); }
    }
}
