// SPDX-License-Identifier: LGPL-3.0-only
package gen.rimprobe;

import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.SplittableRandom;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityBufferPool;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.generator.NoiseFunction.Sampler;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.Noise;
import net.minecraft.world.level.levelgen.synth.NoiseStack;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;

public final class RimProbe {
    private static final boolean CHECK = "1".equals(System.getenv("RIM_PROBE"));
    private static final boolean TIME = "1".equals(System.getenv("RIM_TIME"));
    private static final long SEED = 20261212L;
    private static final long OTHER_SEED = -7046029254386353131L;
    private static final int SIDE = 8;
    private static final int GRID_VALUES = 5 * 49 * 5;
    private static final int WORKERS = 4;
    private static final int PAD = 11;
    private static final float POISON = Float.intBitsToFloat(0x7fc04321);
    private static final String PERLIN_STACK = NoiseStack.class.getName() + "$Perlin";
    private static final SamplerContext CONTEXT = SamplerContext.EMPTY_UNCACHED;
    private static volatile long timingSink;

    private RimProbe() {}

    public static boolean enabled() {
        return CHECK || TIME;
    }

    public static void run(RegistryAccess registries) throws Exception {
        int checks = CHECK ? check(registries) : 0;
        if (CHECK) JoinedEdges.verify();
        if (CHECK) geodes();
        int measurements = TIME ? time(registries) : 0;
        System.out.printf(Locale.ROOT, "RIM_DONE checks=%d measurements=%d%n", checks, measurements);
    }

    private static void geodes() throws Exception {
        boolean grid = "1".equals(System.getenv("GEODE_PROBE"));
        Class<?> type = grid ? Class.forName("com.ishland.c2me.opts.worldgen.vanilla.common.geode.GeodeNoiseGrid") : null;
        var sha = MessageDigest.getInstance("SHA-256");
        int count = 0;
        for (long seed : new long[]{0L, SEED, OTHER_SEED}) {
            var source = net.minecraft.world.level.levelgen.synth.NormalNoise.createParity(-4, 1.0).create(RandomSource.create(seed));
            for (int start : new int[]{0, -1355, 29999888, -29999933}) {
                var min = new net.minecraft.core.BlockPos(start, -48, -start);
                var max = min.offset(32,32,32);
                Noise actual = grid ? (Noise)type.getMethod("prepare", Noise.class, min.getClass(), min.getClass())
                        .invoke(null, source, min, max) : source;
                if (actual == null) throw new AssertionError("Geode fast path not exercised");
                for (var pos : net.minecraft.core.BlockPos.betweenClosed(min, max)) {
                    int x = pos.getX(), y = pos.getY(), z = pos.getZ();
                    int bits = Float.floatToRawIntBits(actual.get(x,y,z));
                    if (bits != Float.floatToRawIntBits(source.get(x,y,z))) throw new AssertionError("Geode " + seed + " " + pos);
                    for (int k = 0; k < 32; k += 8) sha.update((byte)(bits >>> k));
                    ++count;
                }
                if (grid) type.getMethod("release").invoke(actual);
            }
        }
        System.out.println("RIM_CHECK route=geode values=" + count + " sha256=" + HexFormat.of().formatHex(sha.digest()));
    }

    private record Point(int x, int z) {}

    private enum Layout {
        GRID, POOLED, SLICED, OVERSIZED,
        CUT_35(3, 5), CUT_45(4, 5), CUT_53(5, 3), CUT_54(5, 4),
        CUT_33(3, 3), CUT_34(3, 4), CUT_43(4, 3), CUT_44(4, 4),
        HEIGHT48, Y_ORIGIN, X_ORIGIN, Z_ORIGIN, X_STEP, Y_STEP, Z_STEP;

        private final int nx, nz;

        Layout() {
            this(5, 5);
        }

        Layout(int nx, int nz) {
            this.nx = nx;
            this.nz = nz;
        }

        DensityVolume at(Point p) {
            int dx = this == X_ORIGIN || nx < 5 ? 4 : 0;
            int dz = this == Z_ORIGIN ? 1 : nz < 5 ? 4 : 0;
            return new DensityVolume(nx, this == HEIGHT48 ? 48 : 49, nz,
                    p.x + dx, this == Y_ORIGIN ? -56 : -64, p.z + dz,
                    this == X_STEP ? 8 : 4, this == Y_STEP ? 4 : 8, this == Z_STEP ? 8 : 4);
        }

        DensityBuffer allocate(int size) {
            return switch (this) {
                case POOLED -> new DensityBufferPool(0).acquire(size);
                case SLICED -> DensityBuffer.createUnpooled(size + PAD).slice(size);
                case OVERSIZED -> DensityBuffer.createUnpooled(size + PAD);
                default -> DensityBuffer.createUnpooled(size);
            };
        }

        boolean crop() {
            return nx != 5 || nz != 5;
        }
    }

    private record Field(long seed, String name, Sampler sampler) {
        boolean candidate(Layout layout) {
            return (layout == Layout.GRID || layout == Layout.POOLED || layout == Layout.SLICED)
                    && sampler.noise().getClass().getName().equals(PERLIN_STACK);
        }
    }

    private static void release(DensityBuffer out) {
        if (out instanceof ScopedDensityBuffer lease) lease.close();
    }

    private static Field field(long seed, String name, Noise noise, String type, double xz, double y) {
        if (!type.equals(noise.getClass().getName())) {
            throw new AssertionError("RIM_TYPE field=" + name + " expected=" + type + " actual=" + noise.getClass().getName());
        }
        return new Field(seed, name, new Sampler(noise, xz, y));
    }

    private static Field[] registered(RegistryAccess registries, long seed) {
        var noise = registries.lookupOrThrow(Registries.NOISE);
        var settings = registries.lookupOrThrow(Registries.NOISE_SETTINGS)
                .getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        var state = RandomState.createForTesting(noise, seed, settings);
        // Vanilla Overworld router scales; use its seeded noise factories, but exercise the actual
        // Sampler entry point even when the running density compiler normally fuses the caller.
        return new Field[]{
                field(seed, "cheese", state.getOrCreateNoise(Noises.CAVE_CHEESE), PERLIN_STACK, 1, 2.0 / 3),
                field(seed, "entrance", state.getOrCreateNoise(Noises.CAVE_ENTRANCE), PERLIN_STACK, .75, .5),
                field(seed, "pillar", state.getOrCreateNoise(Noises.PILLAR), PERLIN_STACK, 25, .3)
        };
    }

    private static List<Field> fields(RegistryAccess registries) {
        var fields = new ArrayList<Field>();
        for (long seed : new long[]{SEED, OTHER_SEED}) {
            var registered = registered(registries, seed);
            fields.addAll(List.of(registered));
            var cheese = registered[0].sampler;
            fields.add(field(seed, "cheese_other_xz", cheese.noise(), PERLIN_STACK, -.875, cheese.yScale()));
            fields.add(field(seed, "cheese_other_y", cheese.noise(), PERLIN_STACK, cheese.xzScale(), .125));

            var rng = RandomSource.create(seed);
            var perlin = new PerlinNoise(rng);
            var smeared = BlendedNoise.createFbm(rng, -7, 85.5515, 12.75);
            var mixed = NoiseStack.builder().add(perlin, .125, .75f).add(new SimplexNoise(rng), .25, -.25f).build();
            fields.add(field(seed, "perlin", perlin, PerlinNoise.class.getName(), .07, .134));
            fields.add(field(seed, "smeared", smeared.getLayer(7), "net.minecraft.world.level.levelgen.synth.SmearedPerlinNoise", .07, .134));
            fields.add(field(seed, "smeared_stack", smeared,
                    NoiseStack.class.getName() + "$SmearedPerlin", 2.1387875, .534696875));
            fields.add(field(seed, "mixed_stack", mixed, NoiseStack.class.getName(), .07, .134));
        }
        return fields;
    }

    // Both generators follow canonical (x,z) order. Shuffles only permute request indices.
    private static Point[] grid(int cx, int cz, int side) {
        var points = new Point[side * side];
        grid(points, 0, cx, cz, side);
        return points;
    }

    private static void grid(Point[] points, int offset, int cx, int cz, int side) {
        for (int i = 0; i < side * side; i++) points[offset + i] = new Point(16 * (cx + i / side), 16 * (cz + i % side));
    }

    private static Point[] scatter(int count, long seed) {
        var rng = new SplittableRandom(seed);
        var points = new Point[count];
        // X intervals are deliberately disjoint and distant enough that no two requests share a face.
        int width = 3_700_000 / count;
        for (int i = 0; i < count; i++) {
            points[i] = new Point(16 * (-1_850_000 + i * width + rng.nextInt(width / 2)),
                    16 * rng.nextInt(-1_850_000, 1_850_000));
        }
        return points;
    }

    private static DensityVolume[] volumes(Layout layout, Point[] points) {
        var volumes = new DensityVolume[points.length];
        for (int i = 0; i < volumes.length; i++) volumes[i] = layout.at(points[i]);
        return volumes;
    }

    private static int[] order(int count, boolean reverse) {
        int[] order = new int[count];
        for (int i = 0; i < count; i++) order[i] = reverse ? count - 1 - i : i;
        return order;
    }

    private static int[] shuffled(int count, long seed) {
        int[] order = order(count, false);
        var rng = new SplittableRandom(seed);
        for (int i = count - 1; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            int t = order[i];
            order[i] = order[j];
            order[j] = t;
        }
        return order;
    }

    private record Table(Field field, Layout layout, DensityVolume[] volumes, int[] bits) {
        static Table capture(Field field, Layout layout, DensityVolume[] volumes) {
            int cells = volumes[0].size();
            int[] bits = new int[volumes.length * cells];
            var out = layout.allocate(cells);
            var sampler = field.sampler;
            try {
                for (int p = 0; p < volumes.length; p++) {
                    out.fill(0f);
                    // Bypass only the Sampler hook, keeping this run's real Java/native noise kernel.
                    sampler.noise().addToVolume(out, volumes[p], sampler.xzScale(), sampler.yScale(), 1f);
                    for (int i = 0; i < cells; i++) bits[p * cells + i] = Float.floatToRawIntBits(out.get(i));
                }
            } finally {
                release(out);
            }
            return new Table(field, layout, volumes, bits);
        }

        void compare(String route, String traversal, int point, DensityBuffer out) {
            var volume = volumes[point];
            Arrays.fill(out.asArrayUnsafe(), POISON);
            field.sampler.sampleVolume(CONTEXT, out, volume);
            for (int i = 0, cells = volume.size(), base = point * cells; i < out.capacity(); i++) {
                int expected = i < cells ? bits[base + i] : i < out.size() ? 0 : Float.floatToRawIntBits(POISON);
                int actual = Float.floatToRawIntBits(out.get(i));
                if (expected != actual) mismatch(route, traversal, volume, i, expected, actual);
            }
        }

        void compareCrop(String route, Table full) {
            for (int p = 0; p < volumes.length; p++) {
                var v = volumes[p];
                var f = full.volumes[p];
                for (int x = 0; x < v.sizeX(); x++) for (int z = 0; z < v.sizeZ(); z++) for (int y = 0; y < v.sizeY(); y++) {
                    int i = v.indexUnchecked(x, y, z);
                    int j = f.indexOfBlock(v.blockX(x), v.blockY(y), v.blockZ(z));
                    int expected = full.bits[p * f.size() + j];
                    int actual = bits[p * v.size() + i];
                    if (expected != actual) mismatch(route, "crop", v, i, expected, actual);
                }
            }
        }

        void mismatch(String route, String traversal, DensityVolume v, int i, int expected, int actual) {
            throw new AssertionError(String.format(Locale.ROOT,
                    "RIM_MISMATCH route=%s order=%s seed=%d field=%s layout=%s index=%d expected=%08x actual=%08x volume=%s",
                    route, traversal, field.seed, field.name, layout, i, expected, actual, v));
        }

        String checksum(MessageDigest sha, ByteBuffer bytes) {
            for (int p = 0; p < volumes.length; p++) {
                var v = volumes[p];
                bytes.clear();
                bytes.putInt(v.minBlockX()).putInt(v.minBlockY()).putInt(v.minBlockZ());
                bytes.putInt(v.sizeX()).putInt(v.sizeY()).putInt(v.sizeZ());
                bytes.putInt(v.stepBlockX()).putInt(v.stepBlockY()).putInt(v.stepBlockZ());
                for (int i = 0, base = p * v.size(); i < v.size(); i++) bytes.putInt(bits[base + i]);
                sha.update(bytes.array(), 0, bytes.position());
            }
            return HexFormat.of().formatHex(sha.digest());
        }
    }

    private static void visit(String route, String traversal, List<Table> tables, int[] order, int lane, int lanes) {
        var outputs = new DensityBuffer[Layout.values().length];
        try {
            for (int i = lane; i < order.length; i += lanes) {
                for (var table : tables) {
                    int slot = table.layout.ordinal();
                    var out = outputs[slot];
                    if (out == null) outputs[slot] = out = table.layout.allocate(table.volumes[0].size());
                    table.compare(route, traversal, order[i], out);
                }
            }
        } finally {
            for (var out : outputs) release(out);
        }
    }

    private static int verify(String route, List<Table> tables, ExecutorService pool) throws Exception {
        int points = tables.getFirst().volumes.length;
        int[] local = order(points, false);
        var barrier = new CyclicBarrier(WORKERS);
        var tasks = new ArrayList<Future<Void>>(WORKERS);
        for (int lane = 0; lane < WORKERS; lane++) {
            int worker = lane;
            tasks.add(pool.submit(() -> {
                var hot = tables.getFirst();
                var out = hot.layout.allocate(hot.volumes[0].size());
                try {
                    barrier.await(10, TimeUnit.SECONDS);
                    // Same source, scale and coordinates on every worker, then adjacent and distinct requests.
                    hot.compare(route, "shared", 0, out);
                } finally {
                    release(out);
                }
                visit(route, "parallel", tables, local, worker, WORKERS);
                return null;
            }));
        }
        for (var task : tasks) task.get(20, TimeUnit.SECONDS);
        visit(route, "local", tables, local, 0, 1);
        visit(route, "reverse", tables, order(points, true), 0, 1);
        visit(route, "shuffled", tables, shuffled(points, 0x72696dL), 0, 1);

        var sha = MessageDigest.getInstance("SHA-256");
        var bytes = ByteBuffer.allocate((9 + GRID_VALUES) * Integer.BYTES);
        for (var t : tables) {
            System.out.printf(Locale.ROOT,
                    "RIM_CHECK route=%s seed=%d field=%s type=%s layout=%s candidate=%b points=%d values=%d sha256=%s%n",
                    route, t.field.seed, t.field.name, t.field.sampler.noise().getClass().getName(),
                    t.layout.name().toLowerCase(Locale.ROOT), t.field.candidate(t.layout), points, t.bits.length,
                    t.checksum(sha, bytes));
        }
        return tables.size();
    }

    private static int check(RegistryAccess registries) throws Exception {
        var fields = fields(registries);
        var pool = Executors.newFixedThreadPool(WORKERS, Thread.ofPlatform().daemon().name("rim-probe-", 0).factory());
        try {
            var center = grid(-4, -4, SIDE);
            var border = new Point[32];
            grid(border, 0, -1_874_999, 1_874_995, 4);
            grid(border, 16, 1_874_995, -1_874_999, 4);
            var centerTables = tables(fields, center);
            int[] control = centerTables.getFirst().bits;
            for (var t : centerTables) {
                boolean changed = t.field.name.startsWith("cheese_other_") || t.field.seed != SEED && t.field.name.equals("cheese");
                if (changed && Arrays.equals(control, t.bits)) {
                    throw new AssertionError("RIM_CONTROL unchanged field=" + t.field.name + " seed=" + t.field.seed);
                }
            }
            int checks = verify("local", centerTables, pool);
            var enclosed = centerTables.getFirst();
            var out = DensityBuffer.createUnpooled(enclosed.volumes[0].size());
            // Warm all four faces of the center at grid index (1,1) before revisiting it.
            for (int pos : new int[]{1, 2 * SIDE + 1, SIDE, SIDE + 2, SIDE + 1}) {
                enclosed.compare("local", "enclosed", pos, out);
            }
            checks += verify("border", tables(fields, border), pool);
            checks += verify("scattered", tables(fields, scatter(32, 0x5ca77eL)), pool);
            // Interleave regular requests with each near-miss layout at the same origins.
            checks += checkLayouts("near_layouts", fields.getFirst(), grid(-2, -2, 4), pool);
            checks += checkLayouts("far_layouts", fields.get(2), border, pool);
            return checks;
        } finally {
            pool.shutdownNow();
        }
    }

    private static List<Table> tables(List<Field> fields, Point[] points) {
        var grid = volumes(Layout.GRID, points);
        return fields.stream().map(field -> Table.capture(field, Layout.GRID, grid)).toList();
    }

    private static int checkLayouts(String route, Field field, Point[] points, ExecutorService pool) throws Exception {
        var layouts = new ArrayList<Table>();
        for (var layout : Layout.values()) {
            var table = Table.capture(field, layout, volumes(layout, points));
            if (layout.crop()) table.compareCrop(route, layouts.getFirst());
            layouts.add(table);
        }
        return verify(route, layouts, pool);
    }

    private static int time(RegistryAccess registries) {
        final int warmup = 6, rounds = 8;
        String[] routes = {"local", "shuffled", "scattered"};
        var samplers = new Field[routes.length][];
        // Same fields and seed, independent caches, and fresh coordinates each round.
        for (int i = 0; i < routes.length; i++) samplers[i] = registered(registries, SEED);
        var out = Layout.GRID.allocate(GRID_VALUES);
        var clock = ManagementFactory.getThreadMXBean();
        boolean cpu = clock.isCurrentThreadCpuTimeSupported() && clock.isThreadCpuTimeEnabled();
        var tokens = new long[routes.length];
        var local = order(SIDE * SIDE, false);
        for (int round = -warmup; round < rounds; round++) {
            int displacement = 32 * (round + warmup);
            var dense = volumes(Layout.GRID, grid(12_000 + displacement, -12_000 - displacement, SIDE));
            var distant = volumes(Layout.GRID, scatter(local.length, 0x5c477eL + round));
            var randomOrder = shuffled(local.length, 0x72696dL + round);
            for (int i = 0; i < routes.length; i++) {
                int kind = (i + round + warmup) % routes.length;
                var volumes = kind == 2 ? distant : dense;
                var order = kind == 0 ? local : randomOrder;
                long cpuStart = cpu ? clock.getCurrentThreadCpuTime() : -1;
                long start = System.nanoTime();
                long token = measure(samplers[kind], volumes, order, out);
                long wallNanos = System.nanoTime() - start;
                long cpuNanos = cpu ? clock.getCurrentThreadCpuTime() - cpuStart : -1;
                tokens[kind] = token;
                if (round >= 0) {
                    int fills = order.length * samplers[kind].length;
                    System.out.printf(Locale.ROOT,
                            "RIM_TIME route=%s round=%d fills=%d values=%d wall_ns=%d cpu_ns=%d token=%016x%n",
                            routes[kind], round, fills, fills * out.size(), wallNanos, cpuNanos, token);
                }
            }
            timingSink = tokens[0] ^ Long.rotateLeft(tokens[1], 17) ^ Long.rotateLeft(tokens[2], 31);
            if (tokens[0] != tokens[1]) throw new AssertionError("RIM_TIME local/shuffled values differ at round=" + round);
        }
        return rounds * routes.length;
    }

    private static long measure(Field[] fields, DensityVolume[] volumes, int[] order, DensityBuffer out) {
        long token = 0;
        for (int p : order) for (int i = 0; i < fields.length; i++) {
            fields[i].sampler.sampleVolume(CONTEXT, out, volumes[p]);
            int index = (37 * p + 211 * i) % out.size();
            token += Long.rotateLeft(Integer.toUnsignedLong(Float.floatToRawIntBits(out.get(index))), p + i);
        }
        return token;
    }
}
