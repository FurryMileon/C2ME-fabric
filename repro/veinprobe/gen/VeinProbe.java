package gen.veinutil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.NoiseRouterData;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.material.rule.OreVeinRule;
import net.minecraft.world.level.levelgen.densityfunction.DensityBufferPool;
import net.minecraft.world.level.levelgen.densityfunction.DensitySamplerSet;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;

public final class VeinProbe {
    public static final boolean REQUESTED = enabled("VEIN_PROBE");

    private static final ResourceKey<MaterialRule> COPPER = ruleKey("overworld/copper_ore_vein");
    private static final ResourceKey<MaterialRule> IRON = ruleKey("overworld/iron_ore_vein");

    private final RandomState state;
    private final MaterialRule copper;
    private final MaterialRule iron;
    private final BiomeResolver biomes;
    private final Set<Holder<Biome>> possibleBiomes;
    private final SamplerContext scratch = SamplerContext.builder()
            .useBufferArena(new DensityBufferPool(0)).enableCaches().build();
    private final DensitySamplerSet samplers;

    private VeinProbe(ServerLevel level) {
        var rules = level.registryAccess().lookupOrThrow(Registries.MATERIAL_RULE);
        copper = rules.getOrThrow(COPPER).value();
        iron = rules.getOrThrow(IRON).value();
        var chunkSource = level.getChunkSource();
        state = chunkSource.randomState();
        samplers = state.samplersWithContext(scratch);
        biomes = level::getUncachedBiome;
        possibleBiomes = chunkSource.getGenerator().getBiomeSource().possibleBiomes();
    }

    public static void run(ServerLevel level) throws ReflectiveOperationException, NoSuchAlgorithmException {
        var probe = new VeinProbe(level);
        try {
            probe.run();
            if (enabled("VEIN_SHARED")) probe.sharedCache(level);
        } finally {
            probe.scratch.clearCaches();
        }
    }

    private void sharedCache(ServerLevel level) throws NoSuchAlgorithmException {
        var registry = level.registryAccess().lookupOrThrow(Registries.DENSITY_FUNCTION);
        var toggle = state.getSampler(NoiseRouterData.getFunction(registry, ResourceKey.create(Registries.DENSITY_FUNCTION,
                Identifier.withDefaultNamespace("overworld/ore_vein/toggle"))));
        var mask = state.getSampler(NoiseRouterData.getFunction(registry, ResourceKey.create(Registries.DENSITY_FUNCTION,
                Identifier.withDefaultNamespace("overworld/ore_vein/mask"))));
        var sha = MessageDigest.getInstance("SHA-256");
        long points = 0;
        for (int height : new int[]{120,121,122,127,128,129,141,161,256,384}) {
            var v = new DensityVolume(16,height,16,2560,-64,-2240);
            var other = new DensityVolume(8,96,8,2560,-64,-2240);
            for (int sequence=0;sequence<6;sequence++) {
                scratch.clearCaches();
                if (sequence==1) toggle.sampleValue(scratch,2561,-37,-2238);
                if (sequence==2) mask.sampleVolume(scratch,DensityBuffer.createUnpooled(other.size()),other);
                var context = new MaterialRuleContext(state.materialSystem(),state,v,samplers,biomes,possibleBiomes);
                var first=(OreVeinRule)(sequence==3 ? iron : copper);
                var second=(OreVeinRule)(sequence==3 ? copper : iron);
                var d0=context.getDensitiesInChunk(first.density(),false);
                var a=first.compile(context);
                if(sequence==4) add(sha, toggle.sampleValue(scratch,2561,-37,-2238));
                var b=second.compile(context);
                var d1=context.getDensitiesInChunk(second.density(),false);
                var richness=context.getDensitiesInChunk(first.richness(),false);
                if(sequence==5) scratch.clearCaches();
                if(sequence==0) toggle.sampleVolume(scratch,DensityBuffer.createUnpooled(other.size()),other);
                for(int x=2560; x<2576; x+=3)for(int z=-2240;z<-2224;z+=5){
                    context.updateXZ(x,z,0,0);
                    for(int y=-65;y<=height-64;y++){
                        context.updateY(1,1,Integer.MIN_VALUE,y);
                        add(sha, d0.get());add(sha,d1.get());add(sha, richness.get());
                        add(sha, mask.sampleValue(scratch,x,y,z));add(sha,toggle.sampleValue(scratch,x,y,z));
                        add(sha, outcomeId(a.tryApply(x,y,z)));add(sha,outcomeId(b.tryApply(x,y,z)));
                        points++;
                    }
                }
            }
        }
        System.out.println("VEIN_SHARED points="+points+" sha256="+HexFormat.of().formatHex(sha.digest()));
    }

    private static void add(MessageDigest sha, float result) {
        int bits=Float.floatToRawIntBits(result);
        for(int i=0;i<4;++i)sha.update((byte)(bits >>> (i*8)));
    }

    private void run() throws ReflectiveOperationException, NoSuchAlgorithmException {
        int chunks = count("VEIN_CHUNKS", 256);
        int warmup = count("VEIN_WARMUP", 0);
        int iterations = count("VEIN_ITERATIONS", 1);
        long seed = state.seed();
        var corpus = corpus(chunks);

        if (enabled("VEIN_GRAPH")) VeinDiagnostics.graph(state, copper, iron);
        var profile = enabled("VEIN_PROFILE") ? new VeinDiagnostics.Prefills() : null;
        int maxPoints = 0;
        for (var test : corpus) maxPoints = Math.max(maxPoints, test.points().size());
        var digest = new Digest(MessageDigest.getInstance("SHA-256"),
                ByteBuffer.allocate(maxPoints * 2 * Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN));
        var reference = pass(corpus, digest, profile);
        long alignedPoints = (long) chunks * 16 * 128 * 16;
        var full = corpus[chunks].expected();
        System.out.println("VEIN_PROBE digest seed=" + seed + " contexts=" + corpus.length
                + " alignedVolumes=" + chunks + " alignedProbes=" + alignedPoints
                + " fullProbes=" + full.size() + " fullOrigin=" + full.minBlockX() + "," + full.minBlockZ()
                + " edgeProbes=" + (reference.probes() - alignedPoints - full.size()) + reference.summary()
                + " order=volume,x,z,y-desc,copper,iron encoding=i32le-state-id,null=-1"
                + " sha256=" + HexFormat.of().formatHex(digest.sha().digest()));
        if (profile != null) profile.print(seed);
        if (enabled("VEIN_PREP")) {
            // Isolate the cost of preparing the two compiled rules, not walking 32K positions.
            for (int i = -10; i < 10; i++) {
                long checksum = 0;
                long start = System.nanoTime();
                for (int j = 0; j < chunks; j++) {
                    var v = corpus[j].expected();
                    scratch.clearCaches();
                    var context = new MaterialRuleContext(state.materialSystem(), state, v, samplers, biomes, possibleBiomes);
                    var c = copper.compile(context);
                    var f = iron.compile(context);
                    int x = v.minBlockX() + 5, z = v.minBlockZ() + 4;
                    context.updateXZ(x,z,0,0);
                    for (int y = -60; y < 50; y += 11) {
                        context.updateY(1,1,Integer.MIN_VALUE,y);
                        checksum = checksum * 31 + outcomeId(c.tryApply(x,y,z));
                        checksum = checksum * 31 + outcomeId(f.tryApply(x,y,z));
                    }
                }
                long nanos = System.nanoTime() - start;
                if (i >= 0) System.out.println("VEIN_PREP ns=" + nanos + " contexts=" + chunks + " checksum=" + checksum);
            }
        }

        if (iterations == 0) return;
        for (int i = 0; i < warmup; i++) {
            checkRepeat(reference, pass(corpus, null, null));
        }
        for (int i = 0; i < iterations; i++) {
            long start = System.nanoTime();
            var measured = pass(corpus, null, null);
            long nanos = System.nanoTime() - start;
            checkRepeat(reference, measured);
            System.out.println("VEIN_PROBE time seed=" + seed + " iteration=" + (i + 1) + " warmup=" + warmup
                    + " contexts=" + corpus.length + measured.summary() + " nanos=" + nanos
                    + " nsPerContext=" + nanos / corpus.length);
        }
    }

    private Counts pass(ProbeVolume[] corpus, Digest digest, VeinDiagnostics.Prefills profile)
            throws IllegalAccessException {
        long probes = 0;
        long copperActive = 0;
        long ironActive = 0;
        ByteBuffer bytes = digest == null ? null : digest.bytes();
        for (var test : corpus) {
            scratch.clearCaches();
            var context = new MaterialRuleContext(state.materialSystem(), state, test.expected(), samplers,
                    biomes, possibleBiomes);
            // Share the context and compile left-to-right as in the vanilla material rule sequence.
            var copperEvaluator = copper.compile(context);
            var ironEvaluator = iron.compile(context);
            var points = test.points();
            for (int ix = 0; ix < points.sizeX(); ix++) {
                int x = points.blockX(ix);
                for (int iz = 0; iz < points.sizeZ(); iz++) {
                    int z = points.blockZ(iz);
                    context.updateXZ(x, z, 0, 0);
                    for (int iy = points.sizeY() - 1; iy >= 0; iy--) {
                        int y = points.blockY(iy);
                        // Only position is relevant to the ore rules; no terrain or water is generated.
                        context.updateY(1, 1, Integer.MIN_VALUE, y);
                        BlockState copperOutcome = copperEvaluator.tryApply(x, y, z);
                        BlockState ironOutcome = ironEvaluator.tryApply(x, y, z);
                        if (copperOutcome != null) copperActive++;
                        if (ironOutcome != null) ironActive++;
                        if (bytes != null) bytes.putInt(outcomeId(copperOutcome)).putInt(outcomeId(ironOutcome));
                    }
                }
            }
            probes += points.size();
            if (digest != null) {
                digest.sha().update(bytes.array(), 0, bytes.position());
                bytes.clear();
            }
            if (profile != null) profile.observe(test.group(), context);
        }
        return new Counts(probes, copperActive, ironActive);
    }

    private static int outcomeId(BlockState outcome) {
        if (outcome == null) return -1;
        int id = Block.BLOCK_STATE_REGISTRY.getId(outcome);
        if (id < 0) throw new IllegalStateException("Unregistered block state from vein evaluator: " + outcome);
        return id;
    }

    private static ProbeVolume[] corpus(int chunks) {
        var random = new Random(42);
        var corpus = new ProbeVolume[chunks + 3];
        for (int i = 0; i < chunks; i++) {
            int x = (random.nextInt(131072) - 65536) * 16;
            int z = (random.nextInt(131072) - 65536) * 16;
            var volume = new DensityVolume(16, 128, 16, x, -64, z);
            corpus[i] = new ProbeVolume("aligned", volume, volume);
        }
        var full = new DensityVolume(16, 384, 16, origin(random), -64, origin(random));
        corpus[chunks] = new ProbeVolume("full", full, full);

        // Visit beyond each face of an unaligned, odd-height prefill volume, including active ore Ys.
        var odd = new DensityVolume(16, 129, 16, -17, -65, 15);
        var fringe = new DensityVolume(18, 131, 18, -18, -66, 14);
        corpus[chunks + 1] = new ProbeVolume("fringe", odd, fringe);

        // Far from origin, with one layer below and above the ordinary Overworld range.
        var border = new DensityVolume(16, 386, 16, 29_999_968, -65, -29_999_984);
        corpus[chunks + 2] = new ProbeVolume("border", border, border);
        return corpus;
    }

    private static int origin(Random random) {
        return random.nextInt(-80_000, 80_000) * 16;
    }

    private static boolean enabled(String name) {
        return "1".equals(System.getenv(name));
    }

    private static int count(String name, int defaultValue) {
        String value = System.getenv(name);
        int count = value == null ? defaultValue : Integer.parseInt(value);
        if (count < 0) throw new IllegalArgumentException(name + " must be nonnegative");
        return count;
    }

    private static ResourceKey<MaterialRule> ruleKey(String id) {
        return ResourceKey.create(Registries.MATERIAL_RULE, Identifier.withDefaultNamespace(id));
    }

    private static void checkRepeat(Counts reference, Counts repeat) {
        if (!reference.equals(repeat)) throw new AssertionError("Vein activity changed: " + reference + " != " + repeat);
    }

    private record ProbeVolume(String group, DensityVolume expected, DensityVolume points) {}
    private record Digest(MessageDigest sha, ByteBuffer bytes) {}
    private record Counts(long probes, long copperActive, long ironActive) {
        String summary() {
            return " probes=" + probes + " evaluations=" + (probes * 2)
                    + " copperActive=" + copperActive + " ironActive=" + ironActive;
        }
    }
}
