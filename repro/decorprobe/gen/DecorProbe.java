package gen.decorprobe;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.FeaturePlacer;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementContext;

public final class DecorProbe {
    private static final Path ORDERED = Path.of("ordered.start");
    private static final Path BENCH = Path.of("bench.start");
    private static final Path FEATURES = Path.of("features.tsv");
    private static final Path TRACE = Path.of("decor-order.tsv");
    private static final List<Bounds> SPECIAL_SITES = "1".equals(System.getenv("V7_SITES"))
            // Same six disjoint 7x7 regions (plus halo) as Ordered's DecorRun replay.
            ? List.of(site(1500, 224), site(-812, 311), site(-119, -1092), site(812, -654), site(16, 5), site(-7777, 4387))
            : List.of();
    private static final ThreadLocal<Frame> FRAME = new ThreadLocal<>();
    private static final AtomicReference<Run> ACTIVE = new AtomicReference<>();
    private static volatile boolean finished;
    private static final boolean MASKS = "1".equals(System.getenv("DECOR_MASKS"));

    public static void observeFilter(PlacementContext context, BlockPos pos, boolean value) {
        if (!MASKS) return;
        var frame = FRAME.get();
        if (frame != null && frame.top != null) frame.masks.check(context.generator(), context.topFeature().orElseThrow(), pos, value);
    }

    private DecorProbe() {
    }

    public static void decorate(ChunkGenerator generator, WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {
        var run = !finished && Level.OVERWORLD.equals(level.getLevel().dimension()) ? open(ORDERED) : null;
        var frame = run != null && run.includes(chunk.getPos()) ? new Frame(level) : null;
        if (frame != null && MASKS) frame.masks = new MaskOracle(generator, chunk);
        var previous = FRAME.get();
        if (frame == null && previous == null) {
            generator.applyBiomeDecoration(level, chunk, structures);
            return;
        }
        FRAME.set(frame);
        try {
            generator.applyBiomeDecoration(level, chunk, structures);
            if (frame != null) run.chunks.add(new ChunkTrace(chunk.getPos(), frame.tops));
        } finally {
            if (previous == null) FRAME.remove();
            else FRAME.set(previous);
        }
    }

    public static void seed(WorldgenRandom random, long seed, int index, int step) {
        random.setFeatureSeed(seed, index, step);
        var frame = FRAME.get();
        if (frame != null && frame.top == null) {
            frame.step = step;
            frame.index = index;
        }
    }

    public static boolean top(FeaturePlacer placer, PlacedFeature placed, RandomSource random, BlockPos origin) {
        var frame = FRAME.get();
        if (frame == null || frame.top != null) return placer.placeWithBiomeCheck(placed, random, origin);
        var key = frame.placedFeatures.getKey(placed);
        var top = new Top(key != null ? key.toString() : "inline/" + frame.name(placed.feature().value()).id,
                frame.step, frame.index);
        var rng = random instanceof WorldgenRandom worldgen ? worldgen : null;
        int before = rng != null ? rng.getCount() : 0;
        frame.hash.reset();
        frame.top = top;
        frame.random = rng;
        try {
            boolean result = placer.placeWithBiomeCheck(placed, random, origin);
            top.accepted = result;
            top.draws = rng == null ? -1 : Integer.toUnsignedLong(rng.getCount() - before);
            top.events = frame.hash.digest();
            frame.tops.add(top);
            return result;
        } finally {
            frame.random = null;
            frame.top = null;
        }
    }

    public static boolean terminal(Feature feature, WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos) {
        var frame = FRAME.get();
        if (frame == null || frame.top == null) return feature.place(level, generator, random, pos);
        var top = frame.top;
        Terminal terminal = top.terminals;
        while (terminal != null && terminal.feature != feature) terminal = terminal.next;
        if (terminal == null) top.terminals = terminal = new Terminal(feature, frame.name(feature), top.terminals);
        top.attempts++;
        terminal.attempts++;
        var hash = frame.hash;
        hash.update((byte) 1);
        hash.update(terminal.name.utf8);
        hash.update((byte) 0);
        putInt(hash, pos.getX());
        putInt(hash, pos.getY());
        putInt(hash, pos.getZ());
        boolean result = feature.place(level, generator, random, pos);
        if (result) {
            top.terminalAccepted++;
            terminal.accepted++;
        }
        hash.update((byte) (result ? 2 : 3));
        return result;
    }

    public static int draw(int value, WorldgenRandom random, int bits) {
        var frame = FRAME.get();
        if (frame != null && frame.random == random) {
            frame.top.rngEvents++;
            frame.hash.update((byte) 4);
            putInt(frame.hash, bits);
            putInt(frame.hash, value);
        }
        return value;
    }

    public static void geometry() {
        var frame = FRAME.get();
        if (frame != null && frame.top != null) frame.top.geometry++;
    }

    public static void read() {
        var frame = FRAME.get();
        if (frame != null && frame.top != null) frame.top.reads++;
    }

    private static Run open(Path marker) {
        if (!Files.isRegularFile(marker)) return null;
        var run = ACTIVE.get();
        if (run != null) return run;
        try {
            var args = Files.readString(marker).strip().split(",");
            int edge = Integer.parseInt(args[0]), width = Integer.parseInt(args[1]), count = Integer.parseInt(args[3]);
            int x = Integer.parseInt(args[6]), z = Integer.parseInt(args[7]);
            var started = new Run(new Bounds(x - 1, x + edge * Math.min(count, width),
                    z - 1, z + edge * ((count + width - 1) / width)));
            return ACTIVE.compareAndSet(null, started) ? started : ACTIVE.get();
        } catch (NoSuchFileException moved) {
            return ACTIVE.get();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Ordered joins the FEATURES requests before it renames the marker on this tick. */
    public static void finishOrdered() {
        if (finished || !Files.isRegularFile(BENCH) || Files.exists(ORDERED) || !Files.isRegularFile(FEATURES)) return;
        // If everything was already generated, emit an empty report rather than silently skipping it.
        var run = open(BENCH);
        finished = true;
        if (run != null) {
            try {
                run.report();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    private static void putInt(MessageDigest hash, int n) {
        hash.update((byte) (n >>> 24));
        hash.update((byte) (n >>> 16));
        hash.update((byte) (n >>> 8));
        hash.update((byte) n);
    }

    private static Bounds site(int x, int z) {
        return new Bounds(x - 1, x + 7, z - 1, z + 7);
    }

    private record Bounds(int minX, int maxX, int minZ, int maxZ) {
        boolean includes(ChunkPos p) {
            return p.x() >= minX && p.x() <= maxX && p.z() >= minZ && p.z() <= maxZ;
        }

        long overlap(Bounds other) {
            return span(Math.max(minX, other.minX), Math.min(maxX, other.maxX))
                    * span(Math.max(minZ, other.minZ), Math.min(maxZ, other.maxZ));
        }

        private static long span(int min, int max) {
            return Math.max(0L, (long) max - min + 1);
        }
    }

    private record Name(String id, byte[] utf8) {
        Name(String id) {
            this(id, id.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static final class Frame {
        final Registry<PlacedFeature> placedFeatures;
        final Registry<Feature> features;
        final List<Top> tops = new ArrayList<>();
        final IdentityHashMap<Feature, Name> names = new IdentityHashMap<>();
        final MessageDigest hash = sha256();
        WorldgenRandom random;
        MaskOracle masks;
        Top top;
        int step = -1, index = -1;

        Frame(WorldGenLevel level) {
            var registries = level.registryAccess();
            placedFeatures = registries.lookupOrThrow(Registries.PLACED_FEATURE);
            features = registries.lookupOrThrow(Registries.FEATURE);
        }

        Name name(Feature feature) {
            Name name = names.get(feature);
            if (name == null) {
                var key = features.getKey(feature);
                var type = feature.getClass();
                String id = key != null ? key.toString() : '<' + (type.isHidden() ? type.getNestHost() : type).getName() + '>';
                names.put(feature, name = new Name(id));
            }
            return name;
        }
    }

    private static final class Top {
        final String name;
        final int step, index;
        boolean accepted;
        long attempts, terminalAccepted, draws, rngEvents, reads, geometry;
        byte[] events;
        Terminal terminals;

        Top(String name, int step, int index) {
            this.name = name;
            this.step = step;
            this.index = index;
        }
    }

    private static final class Terminal {
        final Feature feature;
        final Name name;
        final Terminal next;
        long attempts, accepted;

        Terminal(Feature feature, Name name, Terminal next) {
            this.feature = feature;
            this.name = name;
            this.next = next;
        }
    }

    private static final class TopTotals {
        long calls, accepted, attempts, terminalAccepted, draws, rngEvents, unknownRng, reads, geometry;

        void add(Top t) {
            calls++;
            if (t.accepted) accepted++;
            attempts += t.attempts;
            terminalAccepted += t.terminalAccepted;
            if (t.draws >= 0) draws += t.draws;
            else unknownRng++;
            rngEvents += t.rngEvents;
            reads += t.reads;
            geometry += t.geometry;
        }

        String row() {
            return calls + "\t" + accepted + "\t" + attempts + "\t" + terminalAccepted + "\t" + draws + "\t"
                    + rngEvents + "\t" + unknownRng + "\t" + (DecorProbePlugin.READS ? Long.toString(reads) : "-") + "\t" + geometry;
        }
    }

    private static final class TerminalTotals {
        long attempts, accepted;
    }

    private record ChunkTrace(ChunkPos pos, List<Top> tops) {
    }

    private static final class Run {
        final Bounds grid;
        final ConcurrentLinkedQueue<ChunkTrace> chunks = new ConcurrentLinkedQueue<>();

        Run(Bounds grid) {
            this.grid = grid;
        }

        boolean includes(ChunkPos pos) {
            if (grid.includes(pos)) return true;
            for (var site : SPECIAL_SITES) if (site.includes(pos)) return true;
            return false;
        }

        long expectedChunks() {
            long expected = grid.overlap(grid);
            for (var site : SPECIAL_SITES) expected += site.overlap(site) - site.overlap(grid);
            return expected;
        }

        void report() throws IOException {
            var sorted = new ArrayList<>(chunks);
            sorted.sort(Comparator.comparingInt((ChunkTrace c) -> c.pos.x()).thenComparingInt(c -> c.pos.z()));
            chunks.clear();
            var features = new TreeMap<String, TopTotals>();
            var terminals = new TreeMap<String, TerminalTotals>();
            var totals = new TopTotals();
            var sha = sha256();
            int distinct = 0;
            ChunkPos last = null;
            var hex = HexFormat.of();
            try (var trace = new BufferedWriter(new OutputStreamWriter(new DigestOutputStream(Files.newOutputStream(TRACE), sha),
                    StandardCharsets.UTF_8))) {
                trace.write("chunk_x\tchunk_z\torder\tstep\tfeature_index\tplaced_feature\taccepted\tterminal_attempts\tterminal_accepted\trng_draws\trng_events\tevent_sha256\n");
                for (var chunk : sorted) {
                    if (!chunk.pos.equals(last)) {
                        distinct++;
                        last = chunk.pos;
                    }
                    String coord = chunk.pos.x() + "\t" + chunk.pos.z() + "\t";
                    if (chunk.tops.isEmpty()) trace.write(coord + "-1\t-\t-\t-\t-\t0\t0\t0\t0\t-\n");
                    int order = 0;
                    for (var t : chunk.tops) {
                        trace.write(coord + order++ + "\t" + t.step + "\t" + t.index + "\t" + t.name + "\t"
                                + (t.accepted ? 1 : 0) + "\t" + t.attempts + "\t" + t.terminalAccepted + "\t"
                                + t.draws + "\t" + t.rngEvents + "\t" + hex.formatHex(t.events) + '\n');
                        totals.add(t);
                        features.computeIfAbsent(t.name, ignored -> new TopTotals()).add(t);
                        for (var terminal = t.terminals; terminal != null; terminal = terminal.next) {
                            var sum = terminals.computeIfAbsent(t.name + '\t' + terminal.name.id, ignored -> new TerminalTotals());
                            sum.attempts += terminal.attempts;
                            sum.accepted += terminal.accepted;
                        }
                    }
                }
            }
            if (MASKS) MaskOracle.report();
            System.out.println("DECOR_PROBE sha256=" + hex.formatHex(sha.digest()) + " chunks=" + distinct + "/" + expectedChunks()
                    + " duplicates=" + (sorted.size() - distinct) + " top_calls=" + totals.calls + " top_accepted=" + totals.accepted
                    + " terminal_attempts=" + totals.attempts + " terminal_accepted=" + totals.terminalAccepted + " rng_draws=" + totals.draws
                    + " rng_events=" + totals.rngEvents + " rng_unknown=" + totals.unknownRng
                    + " block_reads=" + (DecorProbePlugin.READS ? Long.toString(totals.reads) : "-"));
            try (var file = Files.newBufferedWriter(Path.of("decor-features.tsv"))) {
                emit(file, "DECOR_FEATURE", "placed_feature\ttop_calls\ttop_accepted\tterminal_attempts\tterminal_accepted\trng_draws\trng_events\trng_unknown\tblock_reads\tore_geometry");
                for (var entry : features.entrySet()) emit(file, "DECOR_FEATURE", entry.getKey() + '\t' + entry.getValue().row());
            }
            try (var file = Files.newBufferedWriter(Path.of("decor-terminals.tsv"))) {
                emit(file, "DECOR_TERMINAL", "placed_feature\tterminal_feature\tattempts\taccepted");
                for (var entry : terminals.entrySet()) {
                    var n = entry.getValue();
                    emit(file, "DECOR_TERMINAL", entry.getKey() + '\t' + n.attempts + '\t' + n.accepted);
                }
            }
        }

        private static void emit(BufferedWriter file, String prefix, String row) throws IOException {
            file.write(row);
            file.write('\n');
            System.out.println(prefix + '\t' + row);
        }
    }
}
