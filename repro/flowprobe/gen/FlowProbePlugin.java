package gen.flowprobe;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

public final class FlowProbePlugin implements IMixinConfigPlugin, Opcodes {
    private static final String HOLDER = "com/ishland/flowsched/scheduler/ItemHolder";
    private static final String STATUS = "Lcom/ishland/flowsched/scheduler/ItemStatus;";
    private static final String FUTURE = "java/util/concurrent/CompletableFuture";
    private static final String FUTURE_DESC = "L" + FUTURE + ";";
    private static final String LIST = "java/util/ArrayList";
    private static final String HOOK = "gen/flowprobe/FlowProbe";
    private static final String PATH = "Ljava/nio/file/Path;";
    private static final String LEVEL_ARG = "(Lnet/minecraft/server/level/ServerLevel;)V";

    @Override
    public void postApply(String targetClassName, ClassNode target, String mixinClassName, IMixinInfo mixinInfo) {
        switch (target.name) {
            case HOLDER -> instrumentHolder(target);
            case "gen/Generate" -> {
                instrumentMarker(method(target, "submit", LEVEL_ARG), "interval.start", "intervalStart");
                instrumentMarker(method(target, "end", LEVEL_ARG), "interval.end", "intervalEnd");
            }
            // FlowServerTarget applies its own lifecycle injections.
            case "net/minecraft/server/MinecraftServer" -> { }
            default -> throw new IllegalStateException("Flow probe: unexpected target " + target.name);
        }
    }

    private static void instrumentHolder(ClassNode target) {
        MethodNode flush = method(target, "flushUnloadedStatus", "(" + STATUS + ")V");
        AbstractInsnNode add = unique(flush, "oldFuture list append", n ->
                call(n, INVOKEVIRTUAL, LIST, "add", "(Ljava/lang/Object;)Z"));
        AbstractInsnNode oldLoad = previous(add);
        AbstractInsnNode oldStore = unique(flush, "loaded future", n ->
                n.getOpcode() == ASTORE && futureArrayRead(previous(n)));
        require(oldLoad instanceof VarInsnNode load && load.getOpcode() == ALOAD
                && oldStore instanceof VarInsnNode store && store.getOpcode() == ASTORE && load.var == store.var
                && futureArrayRead(previous(oldStore)), flush, "list argument is not the loaded future slot");
        countSlot(flush, add, "flushSlot");
        flush.instructions.insert(hook("flushCall", "()V"));
        flush.instructions.insert(unique(flush, "flush list allocation", n ->
                call(n, INVOKESPECIAL, LIST, "<init>", "()V")), hook("flushList", "()V"));

        MethodNode status = method(target, "setStatus", "(" + STATUS + "Z)Z");
        AbstractInsnNode complete = unique(status, "downgrade exceptional completion", n ->
                call(n, INVOKEVIRTUAL, FUTURE, "completeExceptionally", "(Ljava/lang/Throwable;)Z"));
        AbstractInsnNode cause = previous(complete);
        require(field(cause, GETSTATIC, "UNLOADED_EXCEPTION", "Ljava/lang/IllegalStateException;")
                && futureArrayRead(previous(cause)), status, "completion receiver is not the downgrade future slot");
        countSlot(status, cause, "downgradeSlot");

        AbstractInsnNode down = null, up = null;
        for (AbstractInsnNode n : status.instructions) {
            if (!field(n, PUTFIELD, "status", STATUS)) continue;
            AbstractInsnNode after = next(next(n));
            if (down == null && call(after, INVOKEVIRTUAL, HOLDER, "getTargetStatus", "()" + STATUS)) down = n;
            else if (up == null && field(after, GETFIELD, "futures", "[" + FUTURE_DESC)) up = n;
            else throw mismatch(status, "unrecognized status write");
        }
        require(down != null && up != null, status, "missing upgrade or downgrade status write");
        status.instructions.insert(down, hook("downgrade", "()V"));
        status.instructions.insert(up, hook("upgrade", "()V"));

        MethodNode release = method(target, "release", "()V");
        release.instructions.insertBefore(unique(release, "successful release return", n -> n.getOpcode() == RETURN),
                hook("release", "()V"));
    }

    private static void countSlot(MethodNode method, AbstractInsnNode before, String counter) {
        // Duplicate the actual operand; leave the original receiver/argument in place.
        InsnList insns = new InsnList();
        insns.add(new InsnNode(DUP));
        insns.add(new FieldInsnNode(GETSTATIC, HOLDER, "UNLOADED_FUTURE", FUTURE_DESC));
        insns.add(hook(counter, "(Ljava/lang/Object;Ljava/lang/Object;)V"));
        method.instructions.insertBefore(before, insns);
        method.maxStack += 2;
    }

    private static void instrumentMarker(MethodNode method, String marker, String counter) {
        AbstractInsnNode create = unique(method, marker + " creation", n -> {
            if (!call(n, INVOKESTATIC, "java/nio/file/Files", "createFile",
                    "(" + PATH + "[Ljava/nio/file/attribute/FileAttribute;)" + PATH)) return false;
            AbstractInsnNode path = previous(previous(previous(n)));
            return call(path, INVOKESTATIC, "java/nio/file/Path", "of", "(Ljava/lang/String;[Ljava/lang/String;)" + PATH)
                    && previous(previous(previous(path))) instanceof LdcInsnNode literal && marker.equals(literal.cst);
        });
        // Do not change phase if creating the marker failed.
        method.instructions.insert(create, hook(counter, "()V"));
    }

    private static boolean futureArrayRead(AbstractInsnNode node) {
        return node != null && node.getOpcode() == AALOAD
                && field(previous(previous(node)), GETFIELD, "futures", "[" + FUTURE_DESC);
    }

    private static boolean field(AbstractInsnNode n, int opcode, String name, String desc) {
        return n instanceof FieldInsnNode access && access.getOpcode() == opcode && access.owner.equals(HOLDER)
                && access.name.equals(name) && access.desc.equals(desc);
    }

    private static boolean call(AbstractInsnNode n, int opcode, String owner, String name, String desc) {
        return n instanceof MethodInsnNode invoke && invoke.getOpcode() == opcode && invoke.owner.equals(owner)
                && invoke.name.equals(name) && invoke.desc.equals(desc);
    }

    private static AbstractInsnNode previous(AbstractInsnNode node) {
        while (node != null && (node = node.getPrevious()) != null) {
            if (node.getOpcode() >= 0) return node;
        }
        return null;
    }

    private static AbstractInsnNode next(AbstractInsnNode node) {
        while (node != null && (node = node.getNext()) != null) {
            if (node.getOpcode() >= 0) return node;
        }
        return null;
    }

    private static MethodInsnNode hook(String name, String desc) {
        return new MethodInsnNode(INVOKESTATIC, HOOK, name, desc, false);
    }

    private static MethodNode method(ClassNode cls, String name, String desc) {
        for (MethodNode m : cls.methods) if (m.name.equals(name) && m.desc.equals(desc)) return m;
        throw new IllegalStateException("Flow probe: missing " + cls.name + '.' + name + desc);
    }

    private static AbstractInsnNode unique(MethodNode m, String site, Predicate<AbstractInsnNode> matches) {
        AbstractInsnNode found = null;
        for (AbstractInsnNode n : m.instructions) {
            if (!matches.test(n)) continue;
            require(found == null, m, "multiple matches for " + site);
            found = n;
        }
        require(found != null, m, "missing " + site);
        return found;
    }

    private static void require(boolean valid, MethodNode method, String why) {
        if (!valid) throw mismatch(method, why);
    }

    private static IllegalStateException mismatch(MethodNode method, String why) {
        return new IllegalStateException("Flow probe: " + method.name + method.desc + ": " + why);
    }

    @Override public void onLoad(String mixinPackage) { }
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) { return true; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) { }
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode target, String mixinClassName, IMixinInfo mixinInfo) { }
}
