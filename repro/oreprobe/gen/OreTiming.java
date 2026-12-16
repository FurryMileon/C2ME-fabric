package gen.oreprobe;

import com.mojang.serialization.MapCodec;
import gen.orehook.OreFeatureInvoker;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkPyramid;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import net.minecraft.world.level.levelgen.structure.templatesystem.RandomBlockMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.RuleTest;

public final class OreTiming {
    private static final long SEED = 0x25481B5E5AD77639L;
    private static final int CALLS = 1024, WARMUP = 8, SAMPLES = 4;

    private OreTiming() {}

    static void run(ServerLevel level, boolean sparse) {
        String variant = sparse ? "sparse" : "dense";
        int baseY = (level.getMinY() + level.getHeight() / 2) & -16;
        var center = new ChunkPos(-2, -3);
        var region = fixture(level, center, baseY);
        var stone = Blocks.STONE.defaultBlockState();
        var rule = new RandomBlockMatchTest(Blocks.STONE, 0.75f);
        int[] sizes = {8, 17, 33, 64};
        var features = new OreFeature[sizes.length];
        var inputs = new Vein[sizes.length][];
        for (int i = 0; i < sizes.length; i++) {
            // Run real palette writes without changing the next invocation's input cells.
            features[i] = new OreFeature(rule, stone, sizes[i]);
            inputs[i] = veins(center, baseY, sizes[i]);
        }

        var thread = ManagementFactory.getThreadMXBean();
        boolean cpu = thread.isCurrentThreadCpuTimeSupported() && thread.isThreadCpuTimeEnabled();
        var alloc = thread instanceof com.sun.management.ThreadMXBean extended
                && extended.isThreadAllocatedMemorySupported() && extended.isThreadAllocatedMemoryEnabled()
                ? extended : null;
        var cpuNs = new long[sizes.length][SAMPLES];
        var bytes = new long[sizes.length][SAMPLES];
        var outcomes = new Outcome[sizes.length];
        for (int round = 0; round < WARMUP + SAMPLES; round++) {
            for (int slot = 0; slot < sizes.length; slot++) {
                int i = (round + slot) % sizes.length;
                var random = random();
                long b0 = alloc == null ? -1 : alloc.getCurrentThreadAllocatedBytes();
                long t0 = cpu ? thread.getCurrentThreadCpuTime() : -1;
                int placed = loop(features[i], region, inputs[i], random);
                long t1 = cpu ? thread.getCurrentThreadCpuTime() : -1;
                long b1 = alloc == null ? -1 : alloc.getCurrentThreadAllocatedBytes();
                var outcome = Outcome.finish(placed, random);
                if (round == 0) outcomes[i] = outcome;
                else if (!outcome.equals(outcomes[i])) throw new AssertionError("ORE_TIMING repeat changed: " + sizes[i]);
                if (round >= WARMUP) {
                    cpuNs[i][round - WARMUP] = t0 < 0 || t1 < 0 ? -1 : t1 - t0;
                    bytes[i][round - WARMUP] = b0 < 0 || b1 < 0 ? -1 : b1 - b0;
                }
            }
        }

        // Replay with an order-sensitive rule only after timing, leaving the hot call site uninstrumented.
        for (int i = 0; i < sizes.length; i++) {
            var trace = new Trace(rule);
            var random = random();
            int placed = loop(new OreFeature(trace, stone, sizes[i]), region, inputs[i], random);
            var outcome = Outcome.finish(placed, random);
            if (trace.visits == 0 || placed == 0 || !outcome.equals(outcomes[i])) {
                throw new AssertionError("ORE_TIMING missing coverage or replay disagrees: " + sizes[i]);
            }
            System.out.printf(Locale.ROOT, "ORE_TIMING variant=%s size=%d seed=%016x baseY=%d callsPerBatch=%d"
                            + " warmupBatches=%d fixture=stone-andesite-idempotent visits=%d placed=%d draws=%d"
                            + " next=%016x order=%016x batchCpuNs=%s batchAllocatedBytes=%s (-1=unavailable)%n",
                    variant, sizes[i], SEED, baseY, CALLS, WARMUP, trace.visits, placed, outcome.draws, outcome.next,
                    trace.hash, Arrays.toString(cpuNs[i]), Arrays.toString(bytes[i]));
        }
    }

    private static int loop(OreFeature feature, WorldGenRegion region, Vein[] inputs, RandomSource random) {
        var invoke = (OreFeatureInvoker) feature;
        int placed = 0;
        for (var v : inputs) {
            if (invoke.oreprobe$invokeDoPlace(region, random, v.x0, v.x1, v.z0, v.z1, v.y0, v.y1,
                    v.xStart, v.zStart, v.width)) placed++;
        }
        return placed;
    }

    private static Vein[] veins(ChunkPos center, int baseY, int size) {
        var random = new XoroshiroRandomSource(SEED);
        float length = size / 8.0f;
        int inset = Mth.ceil(length) + Mth.ceil(size / 16.0f + 0.5f);
        var inputs = new Vein[CALLS];
        for (int i = 0; i < inputs.length; i++) {
            int x = center.getMinBlockX() + random.nextInt(16), z = center.getMinBlockZ() + random.nextInt(16);
            int y = baseY + random.nextInt(16);
            float angle = random.nextFloat() * (float) Math.PI;
            double dx = Math.sin(angle) * length, dz = Math.cos(angle) * length;
            inputs[i] = new Vein(x + dx, x - dx, z + dz, z - dz, y + random.nextInt(3) - 2,
                    y + random.nextInt(3) - 2, x - inset, z - inset, 2 * inset);
        }
        return inputs;
    }

    private static WorldGenRegion fixture(ServerLevel level, ChunkPos center, int baseY) {
        var step = ChunkPyramid.GENERATION_PYRAMID.getStepTo(ChunkStatus.FEATURES);
        var palettes = PalettedContainerFactory.create(level.registryAccess());
        var biome = level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
        var holders = StaticCache2D.<GenerationChunkHolder>create(center.x(), center.z(), step.blockStateWriteRadius(),
                (x, z) -> {
                    var chunk = new ProtoChunk(new ChunkPos(x, z), UpgradeData.EMPTY, level, palettes, null);
                    chunk.setPersistedStatus(step.directDependencies().get(center.getChessboardDistance(x, z)));
                    chunk.fillBiomes((bx, by, bz) -> biome);
                    var sections = chunk.getSections();
                    int first = Math.max(0, chunk.getSectionIndex(baseY - 8));
                    int last = Math.min(sections.length - 1, chunk.getSectionIndex(baseY + 23));
                    for (int i = first; i <= last; i++) {
                        var states = new PalettedContainer<>(Blocks.STONE.defaultBlockState(), palettes.blockStatesStrategy());
                        states.fillUnchecked(0, 0, 0, 3, 15, 15, Blocks.ANDESITE.defaultBlockState());
                        sections[i] = new LevelChunkSection(states, sections[i].getBiomes());
                    }
                    return new FixedHolder(chunk);
                });
        var middle = holders.get(center).getChunkIfPresentUnchecked(step.directDependencies().get(0));
        return new WorldGenRegion(level, holders, step, middle);
    }

    private static WorldgenRandom random() {
        return new WorldgenRandom(new XoroshiroRandomSource(~SEED));
    }

    private record Vein(double x0, double x1, double z0, double z1, double y0, double y1,
                        int xStart, int zStart, int width) {}

    private record Outcome(int placed, int draws, long next) {
        static Outcome finish(int placed, WorldgenRandom random) {
            return new Outcome(placed, random.getCount(), random.nextLong());
        }
    }

    private static final class Trace implements RuleTest {
        private final RuleTest rule;
        private long hash = 0xCBF29CE484222325L;
        private int visits;

        Trace(RuleTest rule) { this.rule = rule; }

        @Override public boolean test(BlockState state, BlockPos pos, RandomSource random) {
            boolean matched = rule.test(state, pos, random);
            visits++;
            hash = (hash ^ pos.asLong()) * 0x100000001B3L;
            long event = ((WorldgenRandom) random).getCount() | (matched ? Long.MIN_VALUE : 0L);
            hash = (hash ^ event) * 0x100000001B3L;
            return matched;
        }

        @Override public MapCodec<? extends RuleTest> codec() {
            throw new UnsupportedOperationException("diagnostic rule is not serialized");
        }
    }

    private static final class FixedHolder extends GenerationChunkHolder {
        private final ProtoChunk chunk;

        FixedHolder(ProtoChunk chunk) {
            super(chunk.getPos());
            this.chunk = chunk;
        }

        @Override public ProtoChunk getChunkIfPresentUnchecked(ChunkStatus status) {
            return status.isOrBefore(chunk.getPersistedStatus()) ? chunk : null;
        }

        @Override public int getTicketLevel() { return ChunkLevel.byStatus(chunk.getPersistedStatus()); }
        @Override public int getQueueLevel() { return getTicketLevel(); }

        @Override protected void addSaveDependency(CompletableFuture<?> dependency) {
            throw new UnsupportedOperationException("detached ore chunks are not saved");
        }
    }
}
