package gen.decorprobe;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Edit existing call sites rather than merging foreign methods into guarded worldgen classes. */
public final class DecorProbePlugin implements IMixinConfigPlugin {
    static final boolean READS = "1".equals(System.getenv("DECOR_READS"));
    private static final String HOOK = "gen/decorprobe/DecorProbe";
    private static final String MC = "net/minecraft/";
    private static final String LEVEL = MC + "world/level/";
    private static final String CHUNK = LEVEL + "chunk/";
    private static final String STATUS = CHUNK + "status/";
    private static final String GEN = LEVEL + "levelgen/";
    private static final String GENERATOR = CHUNK + "ChunkGenerator";
    private static final String TASKS = STATUS + "ChunkStatusTasks";
    private static final String PLACER = GEN + "placement/FeaturePlacer";
    private static final String PLACED = GEN + "placement/PlacedFeature";
    private static final String FEATURE = GEN + "feature/Feature";
    private static final String RNG = GEN + "WorldgenRandom";
    private static final String REGION = MC + "server/level/WorldGenRegion";
    private static final String POS = ref(MC + "core/BlockPos");
    private static final String RANDOM = ref(MC + "util/RandomSource");
    private static final String WORLD = ref(LEVEL + "WorldGenLevel");
    private static final String ACCESS = ref(CHUNK + "ChunkAccess");
    private static final String DECORATE = "(" + WORLD + ACCESS + ref(LEVEL + "StructureManager") + ")V";
    private static final String TOP = "(" + ref(PLACED) + RANDOM + POS + ")Z";
    private static final String TERMINAL = "(" + WORLD + ref(GENERATOR) + RANDOM + POS + ")Z";
    private static final String GENERATE = "(" + ref(STATUS + "WorldGenContext") + ref(STATUS + "ChunkStep")
            + ref(MC + "util/StaticCache2D") + ACCESS + ")Ljava/util/concurrent/CompletableFuture;";

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return READS || !targetClassName.equals(REGION.replace('/', '.'));
    }

    @Override
    public void postApply(String targetClassName, ClassNode target, String mixinClassName, IMixinInfo mixinInfo) {
        switch (target.name) {
            case TASKS -> replaceCalls(method(target, "generateFeatures", GENERATE), GENERATOR,
                    "applyBiomeDecoration", DECORATE, "decorate", 1);
            case GENERATOR -> {
                var method = method(target, "applyBiomeDecoration", DECORATE);
                replaceCalls(method, RNG, "setFeatureSeed", "(JII)V", "seed", 2);
                replaceCalls(method, PLACER, "placeWithBiomeCheck", TOP, "top", 1);
            }
            case PLACER -> replaceCalls(method(target, "place", "(" + ref(PLACED) + RANDOM + POS + "Z)Z"),
                    FEATURE, "place", TERMINAL, "terminal", 2);
            case GEN + "feature/OreFeature" -> method(target, "doPlace", "(" + WORLD + RANDOM + "DDDDDDIII)Z")
                    .instructions.insert(hook("geometry", "()V"));
            case RNG -> {
                var method = method(target, "next", "(I)I");
                int exits = 0;
                for (var insn : method.instructions.toArray()) {
                    if (insn.getOpcode() != Opcodes.IRETURN) continue;
                    var append = new InsnList();
                    append.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    append.add(new VarInsnNode(Opcodes.ILOAD, 1));
                    append.add(hook("draw", "(I" + ref(RNG) + "I)I"));
                    method.instructions.insertBefore(insn, append);
                    exits++;
                }
                requireCount("WorldgenRandom.next returns", exits, 2);
            }
            case REGION -> {
                if (READS) method(target, "getBlockState", "(" + POS + ")" + ref(LEVEL + "block/state/BlockState"))
                        .instructions.insert(hook("read", "()V"));
            }
            default -> { } // DecorTick uses an ordinary callback outside worldgen.
        }
    }

    private static MethodNode method(ClassNode cls, String name, String descriptor) {
        for (var method : cls.methods) {
            if (method.name.equals(name) && method.desc.equals(descriptor)) return method;
        }
        throw new IllegalStateException("Decor probe missing " + cls.name + '.' + name + descriptor);
    }

    private static void replaceCalls(MethodNode method, String owner, String name, String desc, String hook, int expected) {
        int found = 0;
        for (var insn : method.instructions.toArray()) {
            if (!(insn instanceof MethodInsnNode call) || !call.owner.equals(owner) || !call.name.equals(name)
                    || !call.desc.equals(desc) || (call.getOpcode() != Opcodes.INVOKEVIRTUAL
                    && call.getOpcode() != Opcodes.INVOKEINTERFACE)) continue;
            method.instructions.set(call, hook(hook, "(" + ref(owner) + desc.substring(1)));
            found++;
        }
        requireCount(method.name + " -> " + owner + '.' + name, found, expected);
    }

    private static void requireCount(String site, int found, int expected) {
        if (found != expected) throw new IllegalStateException("Decor probe: " + site + ": expected " + expected + ", got " + found);
    }

    private static MethodInsnNode hook(String name, String desc) {
        return new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, name, desc, false);
    }

    private static String ref(String name) {
        return "L" + name + ';';
    }
}
