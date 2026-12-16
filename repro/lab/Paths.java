package coverage;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Optional diagnostic agent. Only the disposable JVM's class bytes are instrumented. */
public final class Paths implements ClassFileTransformer {
    private static final String SHARED_GUARDS = "com.ishland.c2me.base.common.util.WorldgenMixins".replace('.', '/');
    private static final String EVENTS = "coverage/Events";
    private record Site(String owner, String method, int id) {}

    private static final Site[] SITES = {
        new Site("com.ishland.c2me.opts.worldgen.vanilla.common.lichen.LichenSearch", "canSkip", 0),
        new Site("com.ishland.c2me.opts.worldgen.vanilla.common.snow.SnowScan", "tryScan", 1),
        new Site("com.ishland.c2me.opts.worldgen.vanilla.common.sculk.VeinOcclusion", "blocked", 2),
        new Site("com.ishland.c2me.opts.worldgen.vanilla.common.dungeon.DungeonValidation", "openings", 3),
        new Site("com.ishland.c2me.opts.worldgen.vanilla.common.surface.SurfaceProgram", "heightLayers", 4),
        new Site("com.ishland.c2me.opts.worldgen.general.common.climate.DepthGroupedClimateTree", "search", 5),
        // MixinExtras has merged the handler into the game class by the time the JVM sees it.
        new Site("net.minecraft.world.level.chunk.BulkSectionAccess", "c2me$releaseInlineSection", 6),
        new Site("com.ishland.c2me.opts.worldgen.vanilla.common.surface.SurfaceProgram", "compileInactive", 7),
        new Site("com.ishland.c2me.opts.worldgen.vanilla.common.surface.OreWitness", "pairedMiss", 8),
        // 9 was SectionWindow.read, which is not present in the 26.4 inputs.
        new Site("com.ishland.c2me.opts.worldgen.vanilla.common.ceiling.PackedHeightScan", "matches", 10),
        new Site("com.ishland.c2me.opts.allocs.common.ore.OreScratch", "borrow", 11),
        new Site("com.ishland.c2me.opts.worldgen.general.common.border.VolumeRim", "sample", 12),
        new Site("com.ishland.c2me.opts.worldgen.general.common.border.PerlinRim", "sampleCleared", 13),
        new Site("com.ishland.c2me.opts.worldgen.vanilla.common.crown.Crown", "emitTreeFaces", 14),
        // 15 was VegetationScan.tryScan, which is not present in the 26.4 inputs.
        new Site("com.ishland.c2me.opts.worldgen.vanilla.common.disk.DiskCandidates", "create", 16),
        new Site("com.ishland.c2me.opts.worldgen.vanilla.common.spring.SpringEligibility", "rejects", 17),
        new Site("com.ishland.c2me.opts.worldgen.general.common.region.NearbySections", "read", 18),
        new Site("com.ishland.c2me.opts.worldgen.general.common.region.NibbleRead", "blockStrategy", 19),
        new Site("com.ishland.c2me.opts.worldgen.general.common.quart.QuartPlaneBuffer", "tryCreate", 20),
        new Site("com.ishland.c2me.opts.worldgen.general.common.fluid.DryState", "known", 21),
        new Site("com.ishland.c2me.opts.worldgen.vanilla.common.geode.GeodeNoiseGrid", "prepare", 22),
        new Site("com.ishland.c2me.opts.worldgen.general.common.ridges.RidgeProgram", "hasActiveKnot", 23),
        new Site("com.ishland.c2me.rewrites.chunksystem.common.dependencies.NeighborValues", "matches", 24),
    };
    private static final Map<String, List<Site>> BY_CLASS = new HashMap<>();
    static {
        for (var site : SITES) BY_CLASS.computeIfAbsent(site.owner.replace('.', '/'), key -> new ArrayList<>()).add(site);
    }

    public static void premain(String ignored, Instrumentation instrumentation) {
        instrumentation.addTransformer(new Paths());
        System.setProperty("coverage.agent", "true");
    }

    @Override
    public byte[] transform(ClassLoader loader, String owner, Class<?> redefined,
                            ProtectionDomain domain, byte[] original) {
        if (owner == null || loader == null || !loader.getClass().getName().startsWith("net.fabricmc.loader.impl.launch.knot.Knot")) return null;
        var sites = BY_CLASS.get(owner);
        boolean guards = owner.equals(SHARED_GUARDS);
        if (sites == null && !guards) return null;
        try {
            var type = new ClassNode();
            new ClassReader(original).accept(type, 0);
            boolean changed = false;
            if (guards) {
                for (var method : type.methods) {
                    if (method.name.equals("allowed") && method.desc.equals("(Ljava/lang/String;)Z")) {
                        for (var op : method.instructions.toArray()) if (op.getOpcode() == Opcodes.IRETURN) {
                            var code = new InsnList();
                            code.add(new InsnNode(Opcodes.DUP));
                            code.add(new VarInsnNode(Opcodes.ALOAD, 0));
                            code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, EVENTS, "guard", "(ZLjava/lang/String;)V", false));
                            method.instructions.insertBefore(op, code);
                        }
                        method.maxStack += 2;
                        changed = true;
                    }
                }
            }
            if (sites != null) {
                for (var site : sites) {
                    boolean woven = false;
                    for (var method : type.methods) {
                        if (method.name.equals(site.method) || site.id == 6 && method.name.endsWith("$" + site.method)) {
                            woven |= instrument(method, site.id);
                        }
                    }
                    if (!woven && site.id != 6) {
                        throw new IllegalStateException("No return site for " + site.method);
                    }
                    if (woven) System.setProperty("coverage.woven." + site.id, "true");
                    changed |= woven;
                }
            }
            if (!changed) return null;
            var dst = new ClassWriter(0);
            type.accept(dst);
            return dst.toByteArray();
        } catch (RuntimeException | LinkageError error) {
            // Instrumentation ignores thrown transformer exceptions; surface errors in the receipt instead.
            System.setProperty("coverage.invalid", owner + ": " + error);
            return null;
        }
    }

    private static boolean instrument(MethodNode method, int id) {
        boolean changed = false;
        for (var instruction : method.instructions.toArray()) {
            int opcode = instruction.getOpcode();
            boolean hit = id == 6 && instruction instanceof MethodInsnNode call
                    && call.owner.equals("net/minecraft/world/level/chunk/LevelChunkSection") && call.name.equals("release");
            if (opcode != Opcodes.IRETURN && opcode != Opcodes.ARETURN && !hit) continue;
            var code = new InsnList();
            boolean synthetic = id == 6 || id == 7;
            code.add(new InsnNode(synthetic ? (hit || id == 7 ? Opcodes.ICONST_1 : Opcodes.ICONST_0) : Opcodes.DUP));
            code.add(new LdcInsnNode(id));
            boolean ref = !synthetic && opcode == Opcodes.ARETURN;
            code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, EVENTS, ref ? "ref" : "record",
                                        ref ? "(Ljava/lang/Object;I)V" : "(II)V", false));
            method.instructions.insertBefore(instruction, code);
            changed = true;
        }
        if (changed) method.maxStack += 2;
        return changed;
    }
}
