// SPDX-License-Identifier: LGPL-3.0-only
package gen.phaseprobe;

import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassHierarchyResolver;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.Label;
import java.lang.classfile.MethodModel;
import java.lang.classfile.MethodTransform;
import java.lang.classfile.TypeKind;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static gen.phaseprobe.PhaseSite.*;
import static java.lang.constant.ConstantDescs.*;

/** Instruments existing method bodies after Knot/Mixin, without merging any methods into MC classes. */
public final class PhaseAgent implements ClassFileTransformer {
    private static final String DRIVER = "gen/Generate";
    private static final ClassDesc DRIVER_CLASS = cls(DRIVER);
    private static final String DRIVER_METHOD = "(Lnet/minecraft/server/level/ServerLevel;)V";
    private static final ClassDesc CLOCK = cls("gen/phaseprobe/PhaseProbe");
    private static final MethodTypeDesc VOID = MethodTypeDesc.of(CD_void);
    private static final MethodTypeDesc PACK = MethodTypeDesc.of(CD_long);
    private static final MethodTypeDesc GET_POS = MethodTypeDesc.of(POS);
    private static final MethodTypeDesc ENTER = MethodTypeDesc.of(CD_long, CD_int);
    private static final MethodTypeDesc FINISH = MethodTypeDesc.of(CD_void, CD_int, CD_long, CD_long);
    private static final MethodTypeDesc FAIL = MethodTypeDesc.of(CD_void, CD_int, CD_long);
    private static final MethodTypeDesc PREPARE = MethodTypeDesc.of(CD_void, CD_int, CD_int, CD_int, CD_int, CD_int, CD_int);
    private static final String CREATE_FILE = "(Ljava/nio/file/Path;[Ljava/nio/file/attribute/FileAttribute;)Ljava/nio/file/Path;";
    private static final String[] DRIVER_FIELDS = {"edge", "width", "warmup", "count", "startX", "startZ"};
    private static final Set<String> OWNERS = Arrays.stream(SITES).map(PhaseSite::owner).collect(Collectors.toUnmodifiableSet());

    public static void premain(String ignored, Instrumentation instrumentation) {
        instrumentation.addTransformer(new PhaseAgent());
    }

    @Override
    public byte[] transform(ClassLoader loader, String owner, Class<?> redefined,
                            ProtectionDomain domain, byte[] original) {
        if (owner == null || (!DRIVER.equals(owner) && !OWNERS.contains(owner))) return null;
        if (loader == null || !loader.getClass().getName().startsWith("net.fabricmc.loader.impl.launch.knot.Knot")) return null;
        try {
            var file = ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(
                    ClassHierarchyResolver.ofResourceParsing(loader).cached()));
            var model = file.parse(original);
            if (DRIVER.equals(owner)) {
                var start = required(model.methods(), "submit", DRIVER_METHOD);
                var end = required(model.methods(), "end", DRIVER_METHOD);
                return file.transformClass(model, (builder, member) -> {
                    if (member instanceof MethodModel method) {
                        if (sameMethod(method, start) || sameMethod(method, end)) {
                            builder.transformMethod(method, MethodTransform.transformingCode(
                                    new Marker(method.methodName().equalsString("submit"))));
                            return;
                        }
                    }
                    builder.with(member);
                });
            }
            var methods = new MethodModel[SITES.length];
            for (int i = 0; i < methods.length; i++) {
                var site = SITES[i];
                if (site.owner().equals(owner)) {
                    methods[i] = required(model.methods(), site.method(), site.type().descriptorString());
                }
            }
            byte[] rewritten = file.transformClass(model, (builder, member) -> {
                if (member instanceof MethodModel method) {
                    for (int i = 0; i < methods.length; i++) {
                        if (methods[i] != null && sameMethod(method, methods[i])) {
                            builder.transformMethod(method, MethodTransform.transformingCode(new Timer(i)));
                            return;
                        }
                    }
                }
                builder.with(member);
            });
            for (int i = 0; i < methods.length; i++) {
                if (methods[i] != null) System.setProperty("phaseprobe.woven." + SITES[i].lane(), "true");
            }
            return rewritten;
        } catch (RuntimeException | LinkageError error) {
            // Instrumentation would otherwise ignore transformer failures and define the input bytes.
            System.setProperty("phaseprobe.invalid", owner + ": " + error);
            System.err.println("Phase probe transform failed: " + owner);
            error.printStackTrace();
            return null;
        }
    }

    private static boolean sameMethod(MethodModel method, MethodModel required) {
        return method.methodName().equalsString(required.methodName().stringValue())
                && method.methodType().equalsString(required.methodType().stringValue());
    }

    private static MethodModel required(Iterable<MethodModel> methods, String name, String descriptor) {
        for (var method : methods) {
            if (method.methodName().equalsString(name) && method.methodType().equalsString(descriptor)
                    && method.code().isPresent()) return method;
        }
        throw new IllegalStateException("Missing phase probe method " + name + descriptor);
    }

    private static final class Marker implements CodeTransform {
        private final boolean opening;
        private final String file;
        private boolean matchedLiteral;
        private int matchedCalls;

        Marker(boolean opening) {
            this.opening = opening;
            this.file = opening ? "interval.start" : "interval.end";
        }

        @Override
        public void accept(CodeBuilder b, CodeElement element) {
            if (element instanceof ConstantInstruction constant && file.equals(constant.constantValue())) {
                matchedLiteral = true;
            }
            if (matchedLiteral && element instanceof InvokeInstruction call
                    && call.owner().asInternalName().equals("java/nio/file/Files")
                    && call.name().equalsString("createFile") && call.type().equalsString(CREATE_FILE)) {
                matchedLiteral = false;
                matchedCalls++;
                if (opening) {
                    for (String field : DRIVER_FIELDS) b.getstatic(DRIVER_CLASS, field, CD_int);
                    b.invokestatic(CLOCK, "prepare", PREPARE);
                } else {
                    b.invokestatic(CLOCK, "close", VOID);
                }
                b.with(element).invokestatic(CLOCK, opening ? "open" : "writeReport", VOID);
            } else {
                b.with(element);
            }
        }

        @Override
        public void atEnd(CodeBuilder b) {
            if (matchedCalls != 1 || matchedLiteral) throw new IllegalStateException("Expected one marker: " + file);
        }
    }

    private static final class Timer implements CodeTransform {
        private final int lane;
        private final PhaseSite site;
        private int clock, chunk;
        private Label start, normal, failure;

        Timer(int lane) {
            this.lane = lane;
            this.site = SITES[lane];
        }

        @Override
        public void atStart(CodeBuilder b) {
            chunk = -1;
            if (site.position() >= 0) {
                chunk = b.allocateLocal(TypeKind.REFERENCE);
                b.aload(b.parameterSlot(site.position())).astore(chunk);
            }
            clock = b.allocateLocal(TypeKind.LONG);
            b.loadConstant(lane).invokestatic(CLOCK, "enter", ENTER).lstore(clock);
            start = b.newBoundLabel();
            normal = b.newLabel();
            failure = b.newLabel();
        }

        @Override
        public void accept(CodeBuilder b, CodeElement element) {
            if (element instanceof ReturnInstruction) b.goto_(normal);
            else b.with(element);
        }

        @Override
        public void atEnd(CodeBuilder b) {
            // Keep the original return value on its stack. Probe calls are outside the target's handlers.
            b.labelBinding(normal).loadConstant(lane).lload(clock);
            if (chunk < 0) {
                b.lconst_0();
            } else {
                Label outside = b.newLabel(), ready = b.newLabel();
                b.lload(clock).lconst_0().lcmp().iflt(outside).aload(chunk);
                if (!site.directPos()) b.invokevirtual(ACCESS, "getPos", GET_POS);
                b.invokevirtual(POS, "pack", PACK).goto_(ready);
                b.labelBinding(outside).lconst_0().labelBinding(ready);
            }
            b.invokestatic(CLOCK, "finish", FINISH).return_(TypeKind.from(site.type().returnType()));
            b.labelBinding(failure).loadConstant(lane).lload(clock).invokestatic(CLOCK, "fail", FAIL).athrow();
            b.exceptionCatchAll(start, normal, failure);
        }
    }
}
