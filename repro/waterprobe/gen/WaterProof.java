package gen.waterprobe;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Random;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;

public final class WaterProof {
    private static final int SIDE = 16;
    private static final int MIN_Y = -64;
    private static final int HEIGHT = 384;
    private static final ContextMap FRESH_FIELDS = ContextMap.builder()
            .set(Beardifier.CONTEXT_KEY, Beardifier.EMPTY).build();
    // Each anchor begins a 2x2 square. The first five straddle the origin and each default world border.
    private static final int[][] ANCHORS = {
            {-1, -1}, {-1_875_000, -1}, {1_874_998, -1}, {-1, -1_875_000}, {-1, 1_874_998},
            {-62, 97}, {145, -103}, {-498, -673}, {887, 366}
    };

    private final NoiseGeneratorSettings settings;
    private final Aquifer.Config config;
    private final Aquifer.Config sliceConfig;
    private final Aquifer.FluidPicker vanillaPicker;
    private final Field cutoff;
    private final Field densityBuffer;
    private final Method columnAirFromY;

    private WaterProof(NoiseGeneratorSettings settings) throws ReflectiveOperationException {
        this.settings = settings;
        if (settings.noiseSettings().height() != HEIGHT || settings.noiseSettings().minY() != MIN_Y) {
            throw new IllegalStateException("Water probe requires the normal Overworld noise height");
        }
        config = settings.aquifers().orElseThrow();
        var slice = DensityFunctions.sliceY(config.fluidLevelFloodednessNoise(), 4_096);
        var exclusion = DensityFunctions.cache(DensityFunctions.add(config.exclusion(), slice));
        sliceConfig = new Aquifer.Config(config.barrierNoise(), config.fluidLevelFloodednessNoise(),
                config.fluidLevelSpreadNoise(), config.lavaNoise(), exclusion, config.surfaceLevel());
        var createFluidPicker = NoiseBasedChunkGenerator.class.getDeclaredMethod(
                "createFluidPicker", NoiseGeneratorSettings.class);
        createFluidPicker.setAccessible(true);
        vanillaPicker = (Aquifer.FluidPicker) createFluidPicker.invoke(null, settings);
        cutoff = readField(Aquifer.NoiseBasedAquifer.class, "skipSamplingAboveY");
        densityBuffer = readField(NoiseChunk.class, "densityBuffer");
        Method bound;
        try {
            bound = Aquifer.NoiseBasedAquifer.class.getMethod("c2me$columnAirFromY");
        } catch (NoSuchMethodException vanilla) {
            bound = null;
        }
        columnAirFromY = bound;
        if (bound != null && System.getenv("WATER_LAYOUT") != null) {
            var api = Class.forName("com.ishland.c2me.opts.worldgen.vanilla.common.aquifer.column.ColumnAir");
            System.out.println("WATER_LAYOUT supported=" + api.getField("SUPPORTED").get(null)
                    + " picker=" + vanillaPicker.getClass().getNestHost() + " hidden=" + vanillaPicker.getClass().isHidden()
                    + " surface=" + config.surfaceLevel().range() + " spread=" + config.fluidLevelSpreadNoise().range());
            for (var df : java.util.List.of(config.surfaceLevel(), config.fluidLevelSpreadNoise(),
                    config.exclusion(), config.barrierNoise(), config.lavaNoise(), config.fluidLevelFloodednessNoise())) {
                System.out.println("WATER_LAYOUT df=" + df.getClass().getName());
            }
            var nodes = new java.util.TreeSet<String>();
            var seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            config.rewrite(new net.minecraft.world.level.levelgen.densityfunction.DfRewriteRule() {
                public net.minecraft.world.level.levelgen.densityfunction.DensityFunction rewrite(
                        net.minecraft.world.level.levelgen.densityfunction.DensityFunction node) {
                    if (seen.add(node)) {
                        var inline = INLINE_REFERENCE.rewrite(node);
                        nodes.add(inline.getClass().getName() + (inline.getClass().getName().contains("Slice")
                                ? ":" + inline.getDebugName() : ""));
                        if (inline != node) rewrite(inline);
                        else node.rewriteChildren(this);
                    }
                    return node;
                }
            });
            nodes.forEach(it -> System.out.println("WATER_GRAPH " + it));
            var origins = new java.util.TreeSet<String>();
            for (var type : new Class<?>[]{Aquifer.NoiseBasedAquifer.class, NoiseChunk.class,
                    NoiseBasedChunkGenerator.class, Aquifer.FluidStatus.class}) {
                for (var method : type.getDeclaredMethods()) {
                    var mix = method.getDeclaredAnnotation(org.spongepowered.asm.mixin.transformer.meta.MixinMerged.class);
                    if (mix != null) origins.add(type.getSimpleName() + ": " + mix.mixin());
                }
            }
            origins.forEach(it -> System.out.println("WATER_LAYOUT mix=" + it));
        }
    }

    public static void run(ServerLevel level) throws ReflectiveOperationException, NoSuchAlgorithmException {
        var registries = level.registryAccess();
        var settings = registries.lookupOrThrow(Registries.NOISE_SETTINGS)
                .getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        var proof = new WaterProof(settings);
        var noises = registries.lookupOrThrow(Registries.NOISE);
        String chunks = System.getenv("WATER_CHUNKS");
        var corpus = corpus(chunks == null ? 128 : Integer.parseInt(chunks));
        String seeds = System.getenv("WATER_SEEDS");
        boolean time = "1".equals(System.getenv("WATER_TIME"));
        for (String value : (seeds == null ? "123456789" : seeds).split(",", -1)) {
            long seed = Long.parseLong(value.strip());
            // No borrowing of the live world's RandomState, its buffer pools, or any of its chunks.
            var state = RandomState.createForTesting(noises, seed, settings);
            proof.run(state, corpus);
            if (time) proof.timeConstruction(state, corpus);
        }
    }

    private void run(RandomState state, DensityVolume[] corpus)
            throws ReflectiveOperationException, NoSuchAlgorithmException {
        var overworld = new Digest(state.seed(), corpus.length, columnAirFromY != null);
        int lowestAboveAquifer = Integer.MAX_VALUE;
        var highFluidVolume = corpus[0];
        for (var volume : corpus) {
            try (var chunk = fresh(state, volume, config, vanillaPicker)) {
                int above = observe(chunk, overworld, settings.seaLevel(), null, false);
                if (above < lowestAboveAquifer) {
                    lowestAboveAquifer = above;
                    highFluidVolume = volume;
                }
            }
        }
        overworld.print("overworld", state.seed(), corpus.length);

        // A low cutoff leaves room for both water and air near the ceiling in this positive control.
        // Keep the Overworld density, surface fields and aquifer algorithm; raise only the picker.
        int raisedLevel = Math.max(highFluidVolume.maxBlockY(), lowestAboveAquifer + 1);
        var raised = new RaisedPicker(vanillaPicker, settings.seaLevel(),
                new Aquifer.FluidStatus(raisedLevel, settings.defaultFluid()));
        var highFluid = new Digest(state.seed(), 1, columnAirFromY != null);
        try (var chunk = fresh(state, highFluidVolume, config, raised)) {
            observe(chunk, highFluid, raisedLevel, raised, false);
        }
        highFluid.print("high-fluid", state.seed(), 1);

        // Only the exclusion graph changes: NoiseChunk uses its standard aquifer factory and picker.
        var slice = new Digest(state.seed(), 1, false);
        try (var chunk = fresh(state, corpus[0], sliceConfig, vanillaPicker)) {
            observe(chunk, slice, settings.seaLevel(), null, true);
        }
        slice.print("slice", state.seed(), 1);

        // This graph contains no slice. A later rule sharing this cache could still
        // read Y+4096. The active aquifer must not skip the cache warm-up at Y.
        var cachedY = DensityFunctions.cache(DensityFunctions.yClampedGradient(3, 4, -1.0F, 1.0F));
        var externalConfig = new Aquifer.Config(config.barrierNoise(), config.fluidLevelFloodednessNoise(),
                cachedY, config.lavaNoise(), config.exclusion(), config.surfaceLevel());
        var external = new Digest(state.seed(), 1, false);
        try (var chunk = fresh(state, corpus[0], externalConfig, vanillaPicker)) {
            observe(chunk, external, settings.seaLevel(), null, true);
        }
        external.print("shared-y-cache", state.seed(), 1);
    }

    private NoiseChunk fresh(RandomState state, DensityVolume volume, Aquifer.Config aquifers,
                             Aquifer.FluidPicker picker) {
        return new NoiseChunk(state, volume, FRESH_FIELDS, settings.noiseRouter().finalDensity(), aquifers, picker);
    }

    private int observe(NoiseChunk chunk, Digest digest, int fluidLevel, RaisedPicker raised, boolean expectUnbounded)
            throws ReflectiveOperationException {
        var aquifer = (Aquifer.NoiseBasedAquifer) chunk.aquifer();
        boolean constructionFlag = aquifer.shouldScheduleFluidUpdate();
        var volume = chunk.volume();
        int aboveAquifer = cutoff.getInt(aquifer) + 1;
        var densities = (ScopedDensityBuffer) densityBuffer.get(chunk);
        var bytes = digest.bytes;
        bytes.putInt(volume.minBlockX()).putInt(volume.minBlockZ()).putInt(aboveAquifer).putInt(fluidLevel)
                .put(bit(constructionFlag));
        if (constructionFlag) digest.constructionFlags++;

        int referenceAirY = Math.max(aboveAquifer, fluidLevel);
        int firstAirIndex = referenceAirY - volume.minBlockY();
        int boundY = columnAirFromY == null ? Integer.MAX_VALUE : (int) columnAirFromY.invoke(aquifer);
        if (expectUnbounded && boundY != Integer.MAX_VALUE) {
            throw new AssertionError("Unsupported Y cache was optimized with column-air bound " + boundY);
        }
        int fastFrom = boundY == Integer.MAX_VALUE ? HEIGHT : boundY - volume.minBlockY();
        if (!expectUnbounded && System.getenv("WATER_LAYOUT") != null
                && digest.bytes.position() < 64 && digest.maxTopY < 0) {
            System.out.println("WATER_LAYOUT sampler=" + chunk.cachingSamplers().getClass().getNestHost()
                    + " rng=" + readField(Aquifer.NoiseBasedAquifer.class, "positionalRandomFactory").get(aquifer).getClass());
        }
        var water = settings.defaultFluid();
        var lava = Blocks.LAVA.defaultBlockState();
        Witness witness = null;
        // Same X-outer/Z-inner traversal as ChunkTerrainBuilder.fillChunk; exhaust the reusable column in place.
        for (int x = 0; x < SIDE; x++) {
            for (int z = 0; z < SIDE; z++) {
                var column = chunk.prepareColumn(x, z);
                boolean prepareFlag = aquifer.shouldScheduleFluidUpdate();
                int topY = column.topBlockY();
                bytes.putInt(topY).putInt(column.surfaceGradientX()).putInt(column.surfaceGradientZ())
                        .put(bit(prepareFlag));
                if (prepareFlag) digest.prepareFlags++;
                digest.minTopY = Math.min(digest.minTopY, topY);
                digest.maxTopY = Math.max(digest.maxTopY, topY);
                for (int i = 0; i < HEIGHT; i++) {
                    var block = column.getBlockForIndex(i);
                    boolean schedule = column.scheduleFluidUpdateForIndex(i);
                    bytes.putInt(outcome(block, schedule));
                    if (block == water) digest.water++;
                    if (block == lava) digest.lava++;
                    if (schedule) {
                        digest.scheduled++;
                        if (witness == null) witness = new Witness(x, i, z);
                    }
                }
                boolean fast = fastFrom < HEIGHT;
                int first = Math.max(column.topIndexY() + 1, fast ? Math.min(firstAirIndex, fastFrom) : firstAirIndex);
                if (first < HEIGHT) {
                    int index = volume.indexUnchecked(x, first, z);
                    for (int i = first; i < HEIGHT; i++) {
                        if (densities.get(index++) < 0.0f) {
                            if (i >= firstAirIndex) digest.highNegativeAir++;
                        }
                    }
                }
            }
        }

        // Invoke the public aquifer method only after the constructor and all prepares have been observed.
        int x = volume.minBlockX();
        int z = volume.minBlockZ();
        if (raised != null && sample(aquifer, bytes, x, fluidLevel - 1, z, -0.5) == water) {
            digest.directWater++;
        }
        bytes.put(bit(witness != null));
        if (witness != null) {
            x = volume.blockX(witness.x());
            z = volume.blockZ(witness.z());
            int index = volume.indexUnchecked(witness.x(), witness.y(), witness.z());
            sample(aquifer, bytes, x, volume.blockY(witness.y()), z, densities.get(index));
        }
        boolean beforeAir = aquifer.shouldScheduleFluidUpdate();
        if (sample(aquifer, bytes, x, referenceAirY, z, -0.5) == NoiseColumn.AIR) {
            digest.directAir++;
        }
        if (beforeAir && !aquifer.shouldScheduleFluidUpdate()) digest.directAirClears++;
        if (raised != null) bytes.putLong(raised.calls).putLong(raised.order);
        digest.flush();
        // Accessor-dependent observations are intentionally outside the vanilla/candidate digest.
        if (boundY != Integer.MAX_VALUE) {
            digest.bound.observe(aquifer, volume, boundY, aboveAquifer, referenceAirY);
            for (int ix = 0; ix < SIDE; ix++) for (int iz = 0; iz < SIDE; iz++) {
                int skipped = 0;
                for (int i = HEIGHT - 1; i >= Math.max(fastFrom, 1); --i) {
                    float d = densities.get(volume.indexUnchecked(ix, i, iz));
                    if (!(d <= 0.0F)) break;
                    int y = volume.blockY(i);
                    if (aquifer.computeSubstance(volume.blockX(ix), y, volume.blockZ(iz), d) != NoiseColumn.AIR) {
                        throw new AssertionError("Skipped nonair: " + volume + " " + ix + "/" + y + "/" + iz);
                    }
                    if (aquifer.shouldScheduleFluidUpdate()) digest.bound.skippedWithFlag++;
                    if (y < aboveAquifer) digest.bound.insideAquifer++;
                    ++skipped;
                }
                if (skipped > 0) digest.bound.fastColumns++;
                digest.bound.fastPositions += skipped;
            }
        }
        return aboveAquifer;
    }

    private static BlockState sample(Aquifer aquifer, ByteBuffer bytes, int x, int y, int z, double density) {
        bytes.putInt(x).putInt(y).putInt(z).putLong(Double.doubleToRawLongBits(density))
                .put(bit(aquifer.shouldScheduleFluidUpdate()));
        var block = aquifer.computeSubstance(x, y, z, density);
        bytes.putInt(outcome(block, aquifer.shouldScheduleFluidUpdate()));
        return block;
    }

    private void timeConstruction(RandomState state, DensityVolume[] corpus) {
        long nanos = 0;
        for (var volume : corpus) {
            long start = System.nanoTime();
            try (var ignored = fresh(state, volume, config, vanillaPicker)) {
                nanos += System.nanoTime() - start;
            }
        }
        System.out.println("WATER_TIME seed=" + state.seed() + " chunks=" + corpus.length
                + " constructorNanos=" + nanos + " nsPerChunk=" + nanos / corpus.length);
    }

    private static DensityVolume[] corpus(int chunks) {
        if (chunks < 1) throw new IllegalArgumentException("WATER_CHUNKS must be positive");
        var corpus = new DensityVolume[chunks];
        var coordinates = new Random(0x26_04_5EEDL);
        int x = 0;
        int z = 0;
        for (int i = 0; i < chunks; i++) {
            int offset = i & 3;
            if (offset == 0) {
                int group = i / 4;
                if (group < ANCHORS.length) {
                    x = ANCHORS[group][0];
                    z = ANCHORS[group][1];
                } else {
                    int radius = switch (group & 3) {
                        case 0 -> 256;
                        case 1 -> 4_096;
                        case 2 -> 65_536;
                        default -> 1_000_000;
                    };
                    x = coordinates.nextInt(-radius, radius - 1);
                    z = coordinates.nextInt(-radius, radius - 1);
                }
            }
            corpus[i] = new DensityVolume(SIDE, HEIGHT, SIDE,
                    (x + (offset & 1)) * SIDE, MIN_Y, (z + (offset >>> 1)) * SIDE);
        }
        return corpus;
    }

    private static Field readField(Class<?> owner, String name) throws ReflectiveOperationException {
        var field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static int outcome(BlockState state, boolean schedule) {
        return ((state == NoiseColumn.SOLID ? -1 : Block.getId(state)) << 1) | bit(schedule);
    }

    private static byte bit(boolean value) {
        return (byte) (value ? 1 : 0);
    }

    private record Witness(int x, int y, int z) {}

    private static final class RaisedPicker implements Aquifer.FluidPicker {
        private final Aquifer.FluidPicker vanilla;
        private final int seaLevel;
        private final Aquifer.FluidStatus raised;
        private long calls;
        private long order;

        private RaisedPicker(Aquifer.FluidPicker vanilla, int seaLevel, Aquifer.FluidStatus raised) {
            this.vanilla = vanilla;
            this.seaLevel = seaLevel;
            this.raised = raised;
        }

        @Override
        public Aquifer.FluidStatus computeFluid(int x, int y, int z) {
            calls++;
            order = ((order * 31 + x) * 31 + y) * 31 + z;
            return y < seaLevel ? vanilla.computeFluid(x, y, z) : raised;
        }
    }

    private static final class BoundStats {
        private int boundedChunks;
        private int belowReference;
        private long fastColumns;
        private long fastPositions;
        private long insideAquifer, skippedWithFlag;
        private int atBoundAirWithoutUpdate;
        private int atBoundQueries;
        private int belowBoundNonAir;
        private int belowBoundQueries;

        private void observe(Aquifer aquifer, DensityVolume volume, int boundY, int aboveAquifer, int referenceAirY) {
            boundedChunks++;
            if (boundY < referenceAirY) belowReference++;
            int x = volume.minBlockX();
            int z = volume.minBlockZ();
            if (querySafe(volume, boundY - 1, aboveAquifer)) {
                belowBoundQueries++;
                if (aquifer.computeSubstance(x, boundY - 1, z, -0.5) != NoiseColumn.AIR) belowBoundNonAir++;
            }
            if (querySafe(volume, boundY, aboveAquifer)) {
                atBoundQueries++;
                if (aquifer.computeSubstance(x, boundY, z, -0.5) == NoiseColumn.AIR
                        && !aquifer.shouldScheduleFluidUpdate()) atBoundAirWithoutUpdate++;
            }
        }

        // The global-picker-only branch is valid even above the volume's sampled aquifer grid.
        private static boolean querySafe(DensityVolume volume, int y, int aboveAquifer) {
            return y >= aboveAquifer || (y >= volume.minBlockY() && y <= volume.maxBlockY());
        }

        private void print(String mode, long seed, int chunks) {
            System.out.println("WATER_BOUND mode=" + mode + " seed=" + seed + " boundedChunks=" + boundedChunks
                    + "/" + chunks + " fastColumns=" + fastColumns + " fastPositions=" + fastPositions
                    + " insideAquifer=" + insideAquifer + " skippedWithFlag=" + skippedWithFlag
                    + " belowReference=" + belowReference + " atBoundAirWithoutUpdate=" + atBoundAirWithoutUpdate
                    + "/" + atBoundQueries + " belowBoundNonAir=" + belowBoundNonAir + "/" + belowBoundQueries);
        }
    }

    private static final class Digest {
        private final MessageDigest sha = MessageDigest.getInstance("SHA-256");
        private final BoundStats bound;
        private final ByteBuffer bytes = ByteBuffer.allocate(SIDE * SIDE * (HEIGHT + 4) * Integer.BYTES + 256)
                .order(ByteOrder.LITTLE_ENDIAN);
        private int minTopY = Integer.MAX_VALUE;
        private int maxTopY = Integer.MIN_VALUE;
        private long constructionFlags;
        private long prepareFlags;
        private long water;
        private long lava;
        private long scheduled;
        private long highNegativeAir;
        private int directWater;
        private int directAir;
        private int directAirClears;

        private Digest(long seed, int chunks, boolean reportBound) throws NoSuchAlgorithmException {
            bound = reportBound ? new BoundStats() : null;
            bytes.putLong(seed).putInt(chunks).putInt(SIDE).putInt(MIN_Y).putInt(HEIGHT);
        }

        private void flush() {
            sha.update(bytes.array(), 0, bytes.position());
            bytes.clear();
        }

        private void print(String mode, long seed, int chunks) {
            long columns = (long) chunks * SIDE * SIDE;
            System.out.println("WATER_PROOF mode=" + mode + " seed=" + seed + " chunks=" + chunks
                    + " columns=" + columns + " blocks=" + columns * HEIGHT + " topY=" + minTopY + ".." + maxTopY
                    + " constructorFlags=" + constructionFlags + " prepareFlags=" + prepareFlags
                    + " water=" + water + " lava=" + lava + " scheduled=" + scheduled
                    + " highNegativeAir=" + highNegativeAir + " directWater=" + directWater
                    + " directAir=" + directAir + " directAirClears=" + directAirClears
                    + " sha256=" + HexFormat.of().formatHex(sha.digest()));
            if (bound != null) bound.print(mode, seed, chunks);
        }
    }
}
