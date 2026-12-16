package gen.climateutil;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.Random;
import java.util.TreeSet;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.Climate.Parameter;
import net.minecraft.world.level.biome.Climate.TargetPoint;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;
import net.minecraft.world.level.biome.NoiseBiomeChunk;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

public final class ClimateProbe {
    private static final LevelHeightAccessor HEIGHT = LevelHeightAccessor.create(-64, 384);
    private static final int[] HORIZONTAL = {0, 1, 2, 3, 5};
    private static final long[] GRID_DEPTHS = {0, 1999, 2000, 4999, 5000, 9000, 10000, 11000};
    private static final long[] EDGE_DEPTHS = {
            -30000, -1, 0, 1, 1999, 2000, 2001, 4999, 5000, 5001, 8999, 9000, 9001,
            9999, 10000, 10001, 10999, 11000, 11001, 12700, 30000
    };
    private static final long PACKED_LIMIT = 1L << 29;

    private record Leaf(int rank, Object raw, Holder<Biome> biome, ResourceKey<Biome> key, Parameter[] bounds) {}
    private record Node(Parameter[] bounds, Node[] children, Leaf leaf) {}

    private final MultiNoiseBiomeSource source;
    private final ThreadLocal<Object> last;
    private final ArrayList<Leaf> leaves = new ArrayList<>();
    private final IdentityHashMap<Object, Leaf> byIdentity = new IdentityHashMap<>();
    private final Node root;
    private final long[][] cuts = new long[HORIZONTAL.length][];
    private final int cells;
    private final MessageDigest digest;

    private final long[] coordinates = new long[7];
    private Leaf best;
    private long bestScore;
    private String phase;
    private int checks;
    private int totalChecks;
    private int alternateTies;

    public static void run(RegistryAccess registries) throws ReflectiveOperationException, NoSuchAlgorithmException {
        System.out.println("CLIMATE_PROBE_BEGIN schema=1");
        var preset = new MultiNoiseBiomeSourceParameterList(MultiNoiseBiomeSourceParameterList.Preset.OVERWORLD,
                registries.lookupOrThrow(Registries.BIOME));
        var probe = new ClimateProbe(preset.parameters());
        try {
            probe.layout();
            probe.ties();
            probe.grid();
            probe.columns();
            probe.chunks(registries);
            System.out.println("CLIMATE_PROBE_OK checks=" + probe.totalChecks + " alternate_ties=" + probe.alternateTies);
        } finally {
            probe.last.remove();
        }
    }

    @SuppressWarnings("unchecked")
    private ClimateProbe(Climate.ParameterList<Holder<Biome>> parameters)
            throws ReflectiveOperationException, NoSuchAlgorithmException {
        source = MultiNoiseBiomeSource.createFromList(parameters);
        digest = MessageDigest.getInstance("SHA-256");
        Object index = field(Climate.ParameterList.class, "index").get(parameters);
        Class<?> treeClass = index.getClass();
        last = (ThreadLocal<Object>) field(treeClass, "lastResult").get(index);
        Object rawRoot = field(treeClass, "root").get(index);
        String name = treeClass.getName();
        ClassLoader loader = treeClass.getClassLoader();
        root = snapshot(rawRoot,
                field(Class.forName(name + "$Node", false, loader), "parameterSpace"),
                field(Class.forName(name + "$SubTree", false, loader), "children"),
                field(Class.forName(name + "$Leaf", false, loader), "value"));

        int count = 1;
        for (int axis = 0; axis < HORIZONTAL.length; axis++) {
            TreeSet<Long> points = new TreeSet<>();
            for (Leaf leaf : leaves) {
                Parameter depth = leaf.bounds[4];
                if (depth.min() != depth.max() || (depth.min() != 0 && depth.min() != 10000)) continue;
                Parameter interval = leaf.bounds[HORIZONTAL[axis]];
                points.add(interval.min());
                points.add(interval.max());
            }
            cuts[axis] = points.stream().mapToLong(Long::longValue).toArray();
            count *= cuts[axis].length - 1;
        }
        cells = count;
        if (leaves.size() != 7595 || cells != 15925) {
            throw failure("unexpected 26.4 overworld layout leaves=" + leaves.size() + " cells=" + cells);
        }
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    @SuppressWarnings("unchecked")
    private Node snapshot(Object raw, Field parameters, Field children, Field value) throws ReflectiveOperationException {
        Parameter[] bounds = (Parameter[]) parameters.get(raw);
        if (value.getDeclaringClass().isInstance(raw)) {
            var biome = (Holder<Biome>) value.get(raw);
            var leaf = new Leaf(leaves.size(), raw, biome, biome.unwrapKey().orElseThrow(), bounds);
            leaves.add(leaf);
            byIdentity.put(raw, leaf);
            return new Node(bounds, null, leaf);
        }
        Object[] rawChildren = (Object[]) children.get(raw);
        Node[] branches = new Node[rawChildren.length];
        for (int i = 0; i < branches.length; i++) branches[i] = snapshot(rawChildren[i], parameters, children, value);
        return new Node(bounds, branches, null);
    }

    private void layout() {
        for (Leaf leaf : leaves) {
            for (Parameter bound : leaf.bounds) {
                add(bound.min());
                add(bound.max());
            }
            digest.update(leaf.key.identifier().toString().getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
        }
        System.out.println("CLIMATE_PROBE_LAYOUT leaves=" + leaves.size() + " cells=" + cells + " sha256=" + hex());
    }

    private void ties() {
        phase = "ties";
        var riverSide = new TargetPoint(0, 4999, 0, 0, 1999, 0);
        var tie = new TargetPoint(0, 4999, 0, 0, 2000, 0);
        var lushSide = new TargetPoint(0, 4999, 0, 0, 2001, 0);
        Leaf cold = cold(tie);
        Leaf river = cold(riverSide);
        Leaf warmRiver = lookup(tie);
        Leaf lush = cold(lushSide);
        Leaf warmLush = lookup(tie);
        Leaf afterTie = lookup(riverSide);
        if (!cold.key.equals(Biomes.RIVER) || !river.key.equals(Biomes.RIVER) || !lush.key.equals(Biomes.LUSH_CAVES)
                || warmRiver != river || warmLush != lush || afterTie != river) {
            throw failure("river/lush tie cold=" + describe(cold) + " river=" + describe(river) + "/" + describe(warmRiver)
                    + " lush=" + describe(lush) + "/" + describe(warmLush) + " next=" + describe(afterTie));
        }
        System.out.println("CLIMATE_PROBE_TIE cold=" + describe(cold) + " prev_river=" + describe(warmRiver)
                + " prev_lush=" + describe(warmLush));
        finishPhase();
    }

    private void grid() {
        phase = "grid";
        long[] column = new long[HORIZONTAL.length];
        for (int cell = 0; cell < cells; cell++) {
            int digits = cell;
            for (int axis = cuts.length - 1; axis >= 0; axis--) {
                int radix = cuts[axis].length - 1;
                column[axis] = cuts[axis][digits % radix];
                digits /= radix;
            }
            for (long depth : GRID_DEPTHS) {
                TargetPoint point = at(column, depth);
                Leaf cold = cold(point);
                // Spot-check the pruned oracle against a flat scan and exercise non-DFS tied predecessors.
                if (cell % 127 == 0) {
                    Leaf alternate = flatAlternate(point, cold);
                    if (alternate != null) {
                        last.set(alternate.raw);
                        if (lookup(point) != alternate) throw failure("previous tie not retained at " + point);
                        alternateTies++;
                    }
                }
            }
        }
        finishPhase();
    }

    private void columns() {
        phase = "columns";
        long[] column = new long[HORIZONTAL.length];
        for (int axis = 0; axis < cuts.length; axis++) {
            for (long cut : cuts[axis]) {
                for (int delta = -1; delta <= 1; delta++) {
                    column[axis] = cut + delta;
                    for (long depth : EDGE_DEPTHS) cold(at(column, depth));
                }
            }
            column[axis] = 0;
        }

        var random = new Random(777);
        for (int i = 0; i < 384; i++) {
            for (int axis = 0; axis < column.length; axis++) {
                long[] boundaries = cuts[axis];
                long cut = boundaries[random.nextInt(boundaries.length)];
                column[axis] = switch (i % 4) {
                    case 0 -> cut + random.nextInt(3) - 1;
                    case 1 -> random.nextInt(60001) - 30000;
                    case 2 -> (random.nextBoolean() ? PACKED_LIMIT : -PACKED_LIMIT) + random.nextInt(5) - 2;
                    default -> axis == i / 4 % column.length ? cut - 1 : cut;
                };
            }
            last.remove();
            for (long depth : EDGE_DEPTHS) lookup(at(column, depth));
            // Change exactly one horizontal coordinate, without discarding the previous lookup.
            column[i / 4 % column.length]++;
            for (int j = EDGE_DEPTHS.length - 1; j >= 0; j--) {
                if (j % 7 == 0) last.set(leaves.get(random.nextInt(leaves.size())).raw);
                lookup(at(column, EDGE_DEPTHS[j]));
            }
        }
        finishPhase();
    }

    private void chunks(RegistryAccess registries) {
        phase = "chunks";
        var factory = PalettedContainerFactory.create(registries);
        var noises = registries.lookupOrThrow(Registries.NOISE);
        var settings = registries.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        var random = new Random(42);
        for (long seed : new long[]{20261212, 0, 123456789}) {
            var state = RandomState.createForTesting(noises, seed, settings);
            var pool = state.acquireDensityBufferPool();
            var context = SamplerContext.builder().enableCaches().useBufferArena(pool).build();
            last.remove();
            try {
                var sampler = state.createClimateSampler(context);
                for (int i = 0; i < 3; i++) {
                    var pos = new ChunkPos(random.nextInt(20001) - 10000, random.nextInt(20001) - 10000);
                    try {
                        chunk(factory, sampler, pos);
                    } finally {
                        context.clearCaches();
                    }
                }
            } finally {
                state.releaseDensityBufferPool(pool);
            }
        }
        finishPhase();
    }

    private void chunk(PalettedContainerFactory factory, Climate.Sampler sampler, ChunkPos pos) {
        int x = pos.x() * 4;
        int y = -16;
        int z = pos.z() * 4;
        var volume = new DensityVolume(4, 96, 4, x * 4, y * 4, z * 4, 4, 4, 4);
        var resolver = source.createResolverForChunk(sampler, x, y, z, 4, 96, 4);
        DensitySampler.Bound[] axes = {sampler.temperature(), sampler.humidity(), sampler.continentalness(),
                sampler.erosion(), sampler.depth(), sampler.weirdness()};
        DensityBuffer[] samples = new DensityBuffer[axes.length];
        for (int i = 0; i < axes.length; i++) {
            samples[i] = DensityBuffer.createUnpooled(volume.size());
            axes[i].sampleVolume(samples[i], volume);
        }
        var chunk = new NoiseBiomeChunk(HEIGHT, pos, factory);
        var resolved = new Leaf[volume.size()];
        chunk.fillSections(factory, (qx, qy, qz) -> {
            int index = volume.indexUnchecked(qx - x, qy - y, qz - z);
            TargetPoint point = Climate.target(samples[0].get(index), samples[1].get(index), samples[2].get(index),
                    samples[3].get(index), samples[4].get(index), samples[5].get(index));
            Leaf previous = previous();
            var holder = resolver.getNoiseBiome(qx, qy, qz);
            if (resolved[index] != null) throw failure("duplicate quart " + qx + "," + qy + "," + qz);
            resolved[index] = observe(point, previous, holder);
            return holder;
        }, HEIGHT);
        for (int dx = 0; dx < 4; dx++) for (int dz = 0; dz < 4; dz++) for (int dy = 0; dy < 96; dy++) {
            Leaf leaf = resolved[volume.indexUnchecked(dx, dy, dz)];
            if (leaf == null || chunk.getNoiseBiome(x + dx, y + dy, z + dz) != leaf.biome) {
                throw failure("quart grid differs at " + (x + dx) + "," + (y + dy) + "," + (z + dz));
            }
        }
    }

    private static TargetPoint at(long[] column, long depth) {
        return new TargetPoint(column[0], column[1], column[2], column[3], depth, column[4]);
    }

    private Leaf cold(TargetPoint point) {
        last.remove();
        return lookup(point);
    }

    private Leaf lookup(TargetPoint point) {
        Leaf previous = previous();
        return observe(point, previous, source.getNoiseBiome(point));
    }

    private Leaf previous() {
        Object raw = last.get();
        if (raw == null) return null;
        Leaf leaf = byIdentity.get(raw);
        if (leaf == null) throw failure("phase=" + phase + " lastResult is not a leaf of the isolated tree");
        return leaf;
    }

    private Leaf observe(TargetPoint point, Leaf previous, Holder<Biome> biome) {
        Leaf actual = previous();
        coordinates(point);
        best = previous;
        bestScore = previous == null ? Long.MAX_VALUE : distance(previous.bounds);
        scan(root);
        if (actual != best || actual == null || biome != best.biome) {
            throw failure("phase=" + phase + " point=" + point + " previous=" + describe(previous)
                    + " expected=" + describe(best) + " actual=" + describe(actual) + " returned=" + biome.unwrapKey());
        }
        add(actual.rank);
        checks++;
        return actual;
    }

    // The full seven-axis metric, in child DFS order, independent of any optimized lookup.
    private void scan(Node node) {
        long score = distance(node.bounds);
        if (score >= bestScore) return;
        if (node.leaf != null) {
            best = node.leaf;
            bestScore = score;
        } else {
            for (Node child : node.children) scan(child);
        }
    }

    private Leaf flatAlternate(TargetPoint point, Leaf cold) {
        coordinates(point);
        long score = distance(cold.bounds);
        Leaf alternate = null;
        for (Leaf leaf : leaves) {
            long cost = distance(leaf.bounds);
            if (cost < score || (cost == score && leaf.rank < cold.rank)) {
                throw failure("flat cold winner differs at " + point + ": " + describe(leaf) + " beats " + describe(cold));
            }
            if (cost == score && leaf != cold && (alternate == null || leaf.biome == cold.biome)) alternate = leaf;
        }
        return alternate;
    }

    private void coordinates(TargetPoint point) {
        coordinates[0] = point.temperature();
        coordinates[1] = point.humidity();
        coordinates[2] = point.continentalness();
        coordinates[3] = point.erosion();
        coordinates[4] = point.depth();
        coordinates[5] = point.weirdness();
    }

    private long distance(Parameter[] bounds) {
        long score = 0;
        for (int i = 0; i < bounds.length; i++) {
            long delta = bounds[i].distance(coordinates[i]);
            score += delta * delta;
        }
        return score;
    }

    private void finishPhase() {
        System.out.println("CLIMATE_PROBE_DIGEST phase=" + phase + " checks=" + checks + " sha256=" + hex());
        totalChecks += checks;
        checks = 0;
    }

    private void add(long word) {
        for (int shift = 0; shift < Long.SIZE; shift += Byte.SIZE) digest.update((byte) (word >>> shift));
    }

    private String hex() {
        return HexFormat.of().formatHex(digest.digest());
    }

    private static String describe(Leaf leaf) {
        return leaf == null ? "none" : leaf.rank + "/" + leaf.key.identifier();
    }

    private static AssertionError failure(String message) {
        return new AssertionError("CLIMATE_PROBE_FAIL " + message);
    }
}
