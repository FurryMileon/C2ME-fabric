package coverage;

import java.io.*;
import java.nio.file.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Offline branch counters on a disposable copy of the kernels only. Never a benchmark input. */
public class Paths {
    public static void main(String[] args) throws Exception {
        try (InputStream in = Files.newInputStream(Path.of(args[0])); OutputStream out = Files.newOutputStream(Path.of(args[1]), StandardOpenOption.CREATE_NEW)) {
            rewrite(in, out, false);
        }
    }
    private static void rewrite(InputStream input, OutputStream output, boolean nested) throws Exception {
        try (var in = new ZipInputStream(input); var out = new ZipOutputStream(output)) {
            for (ZipEntry file; (file = in.getNextEntry()) != null; ) {
                String name=file.getName(); byte[] content=in.readAllBytes();
                if (!nested && name.startsWith("META-INF/jars/c2me-opts-worldgen-kernels-") && name.endsWith(".jar")) {
                    var data=new ByteArrayOutputStream();
                    rewrite(new ByteArrayInputStream(content), data, true);
                    content=data.toByteArray();
                } else if(nested && name.endsWith(".class")) content=instrument(content);
                out.putNextEntry(new ZipEntry(name)); out.write(content); out.closeEntry();
            }
            if(nested) {
                out.putNextEntry(new ZipEntry("coverage/Events.class"));
                try (var data=Events.class.getResourceAsStream("Events.class")) { data.transferTo(out); }
                out.closeEntry();
            }
        }
    }
    private static byte[] instrument(byte[] bytes) {
        ClassNode type=new ClassNode();new ClassReader(bytes).accept(type,0);
        String simple=type.name.substring(type.name.lastIndexOf('/')+1);
        for (MethodNode m:type.methods) {
            if (simple.equals("RegionView") && m.name.equals("allowed")) {
                for (var op:m.instructions.toArray()) if (op.getOpcode()==Opcodes.IRETURN) {
                    var q=new InsnList();q.add(new InsnNode(Opcodes.DUP));q.add(new VarInsnNode(Opcodes.ALOAD,0));
                    q.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"coverage/Events","guard","(ZLjava/lang/String;)V",false));
                    m.instructions.insertBefore(op,q);
                }
                m.maxStack+=2;
            }
            int id=switch(simple+"."+m.name) {
                case "LichenSearch.canSkip" -> 0;
                case "SnowScan.tryScan" -> 1;
                case "VeinOcclusion.blocked" -> 2;
                case "DungeonValidation.openings" -> 3;
                case "SurfaceProgram.heightLayers" -> 4;
                case "DepthGroupedClimateTree.search" -> 5;
                case "MixinBulkSectionAccess.c2me$releaseInlineSection" -> 6;
                case "SurfaceProgram.compileInactive" -> 7;
                case "OreWitness.pairedMiss" -> 8;
                case "SectionWindow.read" -> 9;
                case "PackedHeightScan.matches" -> 10;
                case "OreScratch.borrow" -> 11;
                default -> -1;
            };
            if (id<0) continue;
            for(var ins:m.instructions.toArray()) {
                int op=ins.getOpcode();
                boolean hit=id==6 && ins instanceof MethodInsnNode call && call.name.equals("release");
                boolean ret=op==Opcodes.IRETURN || op==Opcodes.ARETURN;
                if(!ret && !hit)continue;
                var out=new InsnList();
                if(id==6 || id==7)out.add(new InsnNode(hit || id==7 ? Opcodes.ICONST_1:Opcodes.ICONST_0));
                else out.add(new InsnNode(Opcodes.DUP));
                out.add(new LdcInsnNode(id));
                boolean ref = id==4 || id==5 || id==9 || id==11;
                out.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"coverage/Events",ref?"ref":"record",ref?"(Ljava/lang/Object;I)V":"(II)V",false));
                m.instructions.insertBefore(ins,out);
            }
            m.maxStack+=2;
        }
        var dst=new ClassWriter(0);type.accept(dst);return dst.toByteArray();
    }
}
