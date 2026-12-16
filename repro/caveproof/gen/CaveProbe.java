package gen.cave;

import gen.measure.Demand;
import java.lang.reflect.Modifier;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.StringJoiner;
import java.util.function.BooleanSupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.NoiseRouterData;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityBufferPool;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.TracyProfiledFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.BinaryFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.ClampFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.LerpFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.UnaryFunction;
import net.minecraft.world.level.levelgen.synth.Noise;
import net.minecraft.world.level.levelgen.synth.NoiseStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
abstract class CaveProbe {
    @Unique private boolean caveproof$started;

    @Inject(method = "tick(Ljava/util/function/BooleanSupplier;)V", at = @At("RETURN"))
    private void caveproof$probe(BooleanSupplier running, CallbackInfo ci)
            throws ReflectiveOperationException, NoSuchAlgorithmException {
        var level = (ServerLevel) (Object) this;
        if (caveproof$started || level.dimension() != Level.OVERWORLD) return;
        caveproof$started = true;

        var key = ResourceKey.create(Registries.DENSITY_FUNCTION,
                Identifier.withDefaultNamespace("overworld/caves/spaghetti_2d"));
        var functions = level.registryAccess().lookupOrThrow(Registries.DENSITY_FUNCTION);
        var state = level.getChunkSource().randomState();
        var sampler = state.getSampler(NoiseRouterData.getFunction(functions, key));
        long seed = state.seed();
        System.out.println("[CaveProbe] sampler seed=" + seed + " key=" + key.identifier());
        if (System.getenv("CAVEPROBE_GRAPH") != null) caveproof$describe("root", sampler, new IdentityHashMap<>());
        var cube = caveproof$cubeBranch(sampler);

        // Private scratch arena, with vanilla's intra-volume cache behavior.
        var context = SamplerContext.builder().useBufferArena(new DensityBufferPool(0)).enableCaches().build();
        try {
            try {
                Demand.driver = Thread.currentThread();
                caveproof$digest(seed, sampler, cube, context);
            } finally {
                Demand.driver = null;
            }
            int warmup = caveproof$iterations("CAVEPROBE_WARMUP");
            int loops = caveproof$iterations("CAVEPROBE_LOOPS");
            if (loops > 0) caveproof$time(seed, sampler, context, warmup, loops);
            if (System.getenv("CAVEPROBE_BLEND") != null) {
                var blend=state.getSampler(NoiseRouterData.getFunction(functions,
                        ResourceKey.create(Registries.DENSITY_FUNCTION, Identifier.withDefaultNamespace("overworld/base_3d_noise"))));
                caveproof$measureBlend(blend, context);
                if (loops>0) caveproof$time(seed, blend, context, warmup, loops);
            }
            if (System.getenv("CAVEPROBE_EXTRA") != null) {
                for (String id : new String[]{"overworld/caves/entrances","overworld/sloped_cheese","overworld/temperature"}) {
                    var other=state.getSampler(NoiseRouterData.getFunction(functions,
                            ResourceKey.create(Registries.DENSITY_FUNCTION, Identifier.withDefaultNamespace(id))));
                    var sha=MessageDigest.getInstance("SHA-256");
                    var data=ByteBuffer.allocate(5*49*5*4).order(ByteOrder.LITTLE_ENDIAN);
                    for(int x = -8; x < 8; ++x) for(int z = -8; z < 8; ++z) {
                        caveproof$sample(other,null,context,caveproof$aligned(x*113,z*2017),data,sha);
                    }
                    System.out.println("[CaveProbe] other key="+id+" seed="+seed+" sha256="+HexFormat.of().formatHex(sha.digest()));
                    if (loops>0) caveproof$time(seed, other, context, warmup, loops);
                }
            }
        } finally {
            context.clearCaches();
        }
    }

    @Unique
    private static void caveproof$measureBlend(DensitySampler root, SamplerContext context) throws NoSuchAlgorithmException {
        var blend=(LerpFunction.Sampler)root;
        var sha=MessageDigest.getInstance("SHA-256");
        var data=ByteBuffer.allocate(5*49*5*4).order(ByteOrder.LITTLE_ENDIAN);
        var out=DensityBuffer.createUnpooled(1225);
        int zero=0, one=0, uniform=0, total=0, runs=0;
        for(int x=-8;x<8;x++) for(int z=-8;z<8;z++) {
            var grid=caveproof$aligned(x*113,z*2017);
            Demand.blendDriver = Thread.currentThread();
            try {
                caveproof$sample(blend,null,context,grid,data,sha);
            } finally {
                Demand.blendDriver = null;
            }
            blend.alpha().sampleVolume(context,out,grid);
            for (int i=0;i<1225;i+=49) {
                int a=0,b=0;
                boolean prevA=false,prevB=false;
                for(int j=i;j<i+49;j++){
                    float f=out.get(j);
                    if(f==0)a++;if(f==1)b++;
                    if((f!=0 && !prevA)||(f!=1 && !prevB))runs++;
                    prevA=f!=0;prevB=f!=1;
                }
                zero+=a;one+=b;total+=49;
                if(a==49||b==49)uniform++;
            }
        }
        System.out.println("[CaveProbe] actual total="+Demand.denseSamples+" eligible="+Demand.maskedSamples+
                " skipped="+Demand.skipped);
        System.out.println("[CaveProbe] blend zero="+zero+" one="+one+" uniform="+uniform+" runs="+runs+
                " total="+total+" sha256="+HexFormat.of().formatHex(sha.digest()));
    }

    @Unique
    private static void caveproof$digest(long seed, DensitySampler sampler, DensitySampler cube, SamplerContext context)
            throws NoSuchAlgorithmException {
        int[] chunks = {-8192, -2049, -513, -127, -31, -8, -2, -1, 0, 1, 3, 12, 39, 127, 1023, 8191};
        DensityVolume[] edges = {
                new DensityVolume(1, 1, 1, 0, -64, 0, 4, 8, 4),
                new DensityVolume(1, 49, 1, -16, -64, 16, 4, 8, 4),
                new DensityVolume(5, 1, 5, -32, 0, 48, 4, 8, 4),
                new DensityVolume(1, 7, 5, -17, -11, 31, 1, 7, 3),
                new DensityVolume(5, 7, 1, -17, 310, -341, 9, 4, 1),
                new DensityVolume(2, 3, 4, -17, -65, -33, 3, 7, 5),
                new DensityVolume(5, 49, 5, -17, -65, 31, 4, 8, 4),
                new DensityVolume(4, 51, 3, -31, -73, -9, 4, 8, 4),
                new DensityVolume(9, 6, 7, -13, -4, -17),
                new DensityVolume(5, 49, 5, 29_999_952, -64, -29_999_984, 4, 8, 4),
                new DensityVolume(5, 49, 5, -29_999_984, -64, 29_999_952, 4, 8, 4)
        };
        var sha = MessageDigest.getInstance("SHA-256");
        int maxPoints = caveproof$aligned(0, 0).size();
        for (var edge : edges) maxPoints = Math.max(maxPoints, edge.size());
        var raw = ByteBuffer.allocate(maxPoints * Float.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        long alignedPoints = 0;
        long alignedB = 0;
        long originB = 0;
        for (int x : chunks) {
            for (int z : chunks) {
                var grid = caveproof$aligned(x, z);
                int b = caveproof$sample(sampler, cube, context, grid, raw, sha);
                alignedPoints += grid.size();
                alignedB += b;
                if (x == 0 && z == 0) originB = b;
            }
        }
        System.out.println("[CaveProbe] demand seed=" + seed + " calls=" + Demand.calls
                + " samples=" + Demand.samples + " aligned=" + alignedPoints);
        long edgePoints = 0;
        long edgeB = 0;
        for (var edge : edges) {
            edgeB += caveproof$sample(sampler, cube, context, edge, raw, sha);
            edgePoints += edge.size();
        }
        System.out.println("[CaveProbe] digest seed=" + seed + " alignedGrids=" + chunks.length * chunks.length
                + " edgeGrids=" + edges.length + " alignedPoints=" + alignedPoints + " edgePoints=" + edgePoints
                + " sha256=" + HexFormat.of().formatHex(sha.digest()));
        if (cube == null) {
            System.out.println("[CaveProbe] B>=1 unavailable: no cube operand of the spaghetti max in this sampler");
        } else {
            System.out.println("[CaveProbe] B>=1 seed=" + seed + " aligned=" + alignedB + "/" + alignedPoints
                    + " edge=" + edgeB + "/" + edgePoints + " origin=" + originB + "/" + caveproof$aligned(0, 0).size());
        }
    }

    @Unique
    private static DensityVolume caveproof$aligned(int chunkX, int chunkZ) {
        return new DensityVolume(5, 49, 5, chunkX * 16, -64, chunkZ * 16, 4, 8, 4);
    }

    @Unique
    private static int caveproof$sample(DensitySampler sampler, DensitySampler cube, SamplerContext context,
            DensityVolume grid, ByteBuffer raw, MessageDigest sha) {
        context.clearCaches();
        try (var out = context.acquireBuffer(grid)) {
            out.fill(Float.NaN);
            sampler.sampleVolume(context, out, grid);
            raw.clear();
            var values = out.asArrayUnsafe();
            int points = grid.size();
            // Vanilla's linear buffer order: X outer, Z middle, Y contiguous.
            for (int i = 0; i < points; i++) raw.putInt(Float.floatToRawIntBits(values[i]));
            sha.update(raw.array(), 0, raw.position());

            if (cube == null) return 0;
            context.clearCaches();
            out.fill(Float.NaN);
            cube.sampleVolume(context, out, grid);
            int bGeOne = 0;
            for (int i = 0; i < points; i++) if (values[i] >= 1.0f) bGeOne++;
            return bGeOne;
        }
    }

    @Unique
    private static DensitySampler caveproof$cubeBranch(DensitySampler root) {
        DensitySampler body = switch (caveproof$unprofiled(root)) {
            case ClampFunction.Sampler clamp -> clamp.input();
            case BinaryFunction.ConstMinSampler min -> min.left();
            default -> root;
        };
        if (caveproof$unprofiled(body) instanceof BinaryFunction.MaxSampler max) {
            if (caveproof$unprofiled(max.right()) instanceof UnaryFunction.CubeSampler) return max.right();
            if (caveproof$unprofiled(max.left()) instanceof UnaryFunction.CubeSampler) return max.left();
        }
        return null;
    }

    @Unique
    private static DensitySampler caveproof$unprofiled(DensitySampler sampler) {
        while (sampler instanceof TracyProfiledFunction.Sampler profiled) sampler = profiled.sampler();
        return sampler;
    }

    @Unique
    private static int caveproof$iterations(String name) {
        int count = Integer.parseInt(System.getenv().getOrDefault(name, "0"));
        if (count < 0) throw new IllegalArgumentException(name + " must be nonnegative");
        return count;
    }

    @Unique
    private static void caveproof$time(long seed, DensitySampler sampler, SamplerContext context, int warmup, int loops) {
        var grids = new DensityVolume[256];
        var random = new java.util.Random(seed ^ 14787659836L);
        for (int i = 0; i < grids.length; ++i) {
            grids[i] = caveproof$aligned(random.nextInt(-80000,80000), random.nextInt(-80000,80000));
        }
        try (var out = context.acquireBuffer(grids[0])) {
            long warmed = caveproof$repeat(sampler, context, out, grids, warmup);
            long start = System.nanoTime();
            long checksum = caveproof$repeat(sampler, context, out, grids, loops);
            long nanos = System.nanoTime() - start;
            System.out.println("[CaveProbe] loop seed=" + seed + " grids=256 warmup=" + warmup + " loops=" + loops
                    + " nanos=" + nanos + " nsPerVolume=" + (double) nanos / loops
                    + " warmChecksum=" + HexFormat.of().toHexDigits(warmed)
                    + " checksum=" + HexFormat.of().toHexDigits(checksum));
        }
    }

    @Unique
    private static long caveproof$repeat(DensitySampler sampler, SamplerContext context, DensityBuffer out,
            DensityVolume[] grids, int iterations) {
        long checksum = 0;
        int points = grids[0].size();
        for (int i = 0; i < iterations; i++) {
            context.clearCaches();
            sampler.sampleVolume(context, out, grids[i & 255]);
            checksum = 31 * checksum + Integer.toUnsignedLong(Float.floatToRawIntBits(out.get(i % points)));
        }
        return checksum;
    }

    @Unique
    private static void caveproof$describe(String path, Object value, IdentityHashMap<Object, String> seen)
            throws ReflectiveOperationException {
        String prefix = "[CaveProbe] graph " + path + " = ";
        if (value instanceof float[] thresholds) {
            var list = new StringJoiner(", ", "[", "]");
            for (float threshold : thresholds) list.add(caveproof$scalar(threshold));
            System.out.println(prefix + list);
        } else if (value == null || value instanceof Number || value instanceof Enum<?> || value instanceof String
                || value instanceof Boolean || value instanceof Character) {
            System.out.println(prefix + caveproof$scalar(value));
        } else {
            String previous = seen.putIfAbsent(value, path);
            if (previous != null) {
                System.out.println(prefix + "-> " + previous);
                return;
            }
            Class<?> type = value.getClass();
            if (value instanceof Object[] entries) {
                System.out.println(prefix + type.getComponentType().getName() + "[" + entries.length + "]");
                for (int i = 0; i < entries.length; i++) caveproof$describe(path + "[" + i + "]", entries[i], seen);
            } else {
                System.out.println(prefix + type.getName());
                if (value instanceof NoiseStack) {
                    var field = NoiseStack.class.getDeclaredField("layers");
                    field.setAccessible(true);
                    caveproof$describe(path + ".layers", field.get(value), seen);
                } else if (!(value instanceof Noise)) {
                    for (Class<?> owner = type; owner != Object.class; owner = owner.getSuperclass()) {
                        for (var field : owner.getDeclaredFields()) {
                            if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) continue;
                            if (!caveproof$shapeField(field.getType())) continue;
                            field.setAccessible(true);
                            caveproof$describe(path + "." + field.getName(), field.get(value), seen);
                        }
                    }
                }
            }
        }
    }

    @Unique
    private static boolean caveproof$shapeField(Class<?> type) {
        return type.isPrimitive() || type.isEnum() || type == String.class || type == float[].class
                || DensitySampler.class.isAssignableFrom(type) || Noise.class.isAssignableFrom(type)
                || type.isArray() && DensitySampler.class.isAssignableFrom(type.getComponentType());
    }

    @Unique
    private static String caveproof$scalar(Object value) {
        return switch (value) {
            case Float f -> f + " [0x" + HexFormat.of().toHexDigits(Float.floatToRawIntBits(f)) + "]";
            case Double d -> d + " [0x" + HexFormat.of().toHexDigits(Double.doubleToRawLongBits(d)) + "]";
            case null, default -> String.valueOf(value);
        };
    }
}
