package com.ishland.c2me.gradle;

import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.Instruction;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.constant.ClassDesc;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipFile;

/**
 * Translates the method names given to {@code WorldgenMixins} checks into runtime names, and fails on a
 * name the class does not have. The sources are written with other names than the game runs with, and the
 * remapper does not touch strings.
 */
public abstract class WorldgenNamesTask extends DefaultTask {
    private static final String OWNER = "com/ishland/c2me/base/common/util/WorldgenMixins";
    private static final String PARAMETERS = "Ljava/lang/Class;Ljava/lang/String;[Ljava/lang/String;)Z";
    private static final Pattern TYPE = Pattern.compile("L([^;]+);");

    /** The compiled classes of the module. */
    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getClasses();

    /** What the classes were compiled against, with the game under the names of the sources. */
    @Classpath
    public abstract ConfigurableFileCollection getClasspath();

    /** Tiny v2 mappings with the namespaces official (runtime) and named (sources). */
    @InputFiles
    @PathSensitive(PathSensitivity.NONE)
    public abstract ConfigurableFileCollection getMappings();

    @OutputDirectory
    public abstract DirectoryProperty getOutput();

    private record Method(String name, String descriptor) {}

    private final Map<String, ClassModel> models = new HashMap<>();
    private final List<ZipFile> jars = new ArrayList<>();
    private final List<Path> directories = new ArrayList<>();

    @TaskAction
    public void generate() throws IOException {
        final Map<String, Set<String>> requested = new TreeMap<>(); // "class\tname" -> classes of the calls
        for (File root : getClasses()) {
            if (!root.isDirectory()) continue;
            try (Stream<Path> files = Files.walk(root.toPath())) {
                for (Path file : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".class"))::iterator) {
                    scan(ClassFile.of().parse(Files.readAllBytes(file)), requested);
                }
            }
        }

        final Path output = getOutput().get().getAsFile().toPath().resolve("c2me-worldgen-names.tsv");
        Files.createDirectories(output.getParent());
        if (requested.isEmpty()) {
            Files.deleteIfExists(output);
            return;
        }

        for (File entry : getClasses()) this.directories.add(entry.toPath());
        try {
            for (File entry : getClasspath()) {
                if (entry.isDirectory()) this.directories.add(entry.toPath());
                else if (entry.getName().endsWith(".jar")) this.jars.add(new ZipFile(entry));
            }
            write(requested, output);
        } finally {
            for (ZipFile jar : this.jars) jar.close();
            this.jars.clear();
        }
    }

    private void write(Map<String, Set<String>> requested, Path output) throws IOException {
        final Map<String, Set<Method>> declared = new TreeMap<>(); // "class\tname" -> declarations in the hierarchy
        final Map<String, Set<String>> owners = new HashMap<>(); // "class\tname" -> classes that declare it
        final Set<String> wanted = new HashSet<>();
        final List<String> stale = new ArrayList<>();
        for (var request : requested.entrySet()) {
            final String[] key = request.getKey().split("\t");
            final Set<Method> methods = new HashSet<>();
            final Set<String> declaring = new HashSet<>();
            final ArrayDeque<String> pending = new ArrayDeque<>(List.of(key[0]));
            final Set<String> seen = new HashSet<>();
            while (!pending.isEmpty()) {
                final String type = pending.pop();
                if (!seen.add(type)) continue;
                final ClassModel model = model(type);
                if (model == null) continue; // of the JDK
                for (MethodModel method : model.methods()) {
                    if (method.methodName().equalsString(key[1])) {
                        methods.add(new Method(key[1], method.methodType().stringValue()));
                        declaring.add(type);
                    }
                }
                model.superclass().ifPresent(parent -> pending.add(parent.asInternalName()));
                for (ClassEntry parent : model.interfaces()) pending.add(parent.asInternalName());
            }
            if (methods.isEmpty()) {
                stale.add(key[0] + "." + key[1] + " (in " + String.join(", ", request.getValue()) + ")");
            }
            declared.put(request.getKey(), methods);
            owners.put(request.getKey(), declaring);
            wanted.addAll(declaring);
        }
        if (!stale.isEmpty()) {
            throw new GradleException("WorldgenMixins.unmodified names methods that do not exist: " + String.join("; ", stale));
        }

        final Map<String, String> officialClasses = new HashMap<>(); // named -> official
        final Map<String, String> official = new HashMap<>(); // named "class name descriptor" -> official name
        readMappings(wanted, officialClasses, official);

        final List<String> lines = new ArrayList<>();
        for (var request : declared.entrySet()) {
            final String[] key = request.getKey().split("\t");
            final String runtimeClass = officialClasses.get(key[0]);
            if (runtimeClass == null) continue; // not renamed: a class of C2ME or a library
            final Set<String> names = new TreeSet<>();
            for (Method method : request.getValue()) {
                // The mappings name a method only where it is first declared. One they do not name anywhere,
                // such as an override of a library method, keeps its name.
                boolean renamed = false;
                for (String owner : owners.get(request.getKey())) {
                    final String mapped = official.get(owner + ' ' + method.name() + ' ' + method.descriptor());
                    if (mapped != null) {
                        names.add(mapped);
                        renamed = true;
                    }
                }
                if (!renamed) names.add(key[1]);
            }
            lines.add(runtimeClass.replace('/', '.') + '\t' + key[1] + '\t' + String.join(",", names));
        }
        Collections.sort(lines);
        Files.write(output, lines, StandardCharsets.UTF_8);
    }

    private void scan(ClassModel model, Map<String, Set<String>> requested) {
        for (MethodModel method : model.methods()) {
            if (method.code().isEmpty()) continue;
            final List<Instruction> instructions = new ArrayList<>();
            for (CodeElement element : method.code().get()) {
                if (element instanceof Instruction instruction) instructions.add(instruction);
            }
            for (int i = 0; i < instructions.size(); i++) {
                if (instructions.get(i) instanceof InvokeInstruction invoke && invoke.owner().asInternalName().equals(OWNER)
                        && ((invoke.name().equalsString("unmodified") || invoke.name().equalsString("onlyWrapped"))
                                && invoke.type().equalsString("(" + PARAMETERS)
                            || invoke.name().equalsString("unmodifiedExcept")
                                && invoke.type().equalsString("(Ljava/util/function/Predicate;" + PARAMETERS))) {
                    collect(model.thisClass().asInternalName(), instructions, i, requested);
                }
            }
        }
    }

    // The arguments are pushed as: class, first name, array length, then array, index, name for the rest.
    private static void collect(String caller, List<Instruction> instructions, int call,
                                Map<String, Set<String>> requested) {
        final List<String> names = new ArrayList<>();
        for (int i = call - 1; i >= 0; i--) {
            final Instruction instruction = instructions.get(i);
            if (instruction instanceof ConstantInstruction constant) {
                if (constant.constantValue() instanceof String name) {
                    names.add(name);
                } else if (constant.constantValue() instanceof ClassDesc type && type.isClassOrInterface()) {
                    final String descriptor = type.descriptorString();
                    final String owner = descriptor.substring(1, descriptor.length() - 1);
                    for (String name : names) {
                        if (name.startsWith("<")) continue; // initialisers keep their names
                        requested.computeIfAbsent(owner + '\t' + name, _ -> new TreeSet<>()).add(caller);
                    }
                    return;
                } else if (!(constant.constantValue() instanceof Integer)) {
                    break;
                }
            } else if (instruction.opcode() != Opcode.ANEWARRAY && instruction.opcode() != Opcode.DUP
                    && instruction.opcode() != Opcode.AASTORE) {
                break;
            }
        }
        throw new GradleException("The arguments of WorldgenMixins.unmodified in " + caller
                + " have to be a class literal and string literals");
    }

    private void readMappings(Set<String> wanted, Map<String, String> officialClasses, Map<String, String> official)
            throws IOException {
        final List<String> lines = Files.readAllLines(getMappings().getSingleFile().toPath(), StandardCharsets.UTF_8);
        final List<String> namespaces = List.of(lines.getFirst().split("\t")).subList(3, lines.getFirst().split("\t").length);
        final int from = namespaces.indexOf("official");
        final int to = namespaces.indexOf("named");
        if (from != 0 || to < 0) throw new GradleException("Unexpected mapping namespaces " + namespaces);

        final Map<String, String> named = new HashMap<>(); // official -> named
        for (String line : lines) {
            if (!line.startsWith("c\t")) continue;
            final String[] parts = line.split("\t");
            named.put(parts[1 + from], parts[1 + to]);
            officialClasses.put(parts[1 + to], parts[1 + from]);
        }
        String owner = null;
        for (String line : lines) {
            if (line.startsWith("c\t")) {
                owner = line.split("\t")[1 + to];
                if (!wanted.contains(owner)) owner = null;
            } else if (owner != null && line.startsWith("\tm\t")) {
                // "", "m", descriptor in the first namespace, one name per namespace
                final String[] parts = line.split("\t");
                final Matcher types = TYPE.matcher(parts[2]);
                final StringBuilder descriptor = new StringBuilder();
                while (types.find()) {
                    types.appendReplacement(descriptor, Matcher.quoteReplacement(
                            "L" + named.getOrDefault(types.group(1), types.group(1)) + ";"));
                }
                types.appendTail(descriptor);
                official.put(owner + ' ' + parts[3 + to] + ' ' + descriptor, parts[3 + from]);
            }
        }
    }

    private ClassModel model(String name) throws IOException {
        if (this.models.containsKey(name)) return this.models.get(name);
        ClassModel model = null;
        final String file = name + ".class";
        for (Path directory : this.directories) {
            if (Files.isRegularFile(directory.resolve(file))) {
                model = ClassFile.of().parse(Files.readAllBytes(directory.resolve(file)));
                break;
            }
        }
        for (ZipFile jar : model == null ? this.jars : List.<ZipFile>of()) {
            final var entry = jar.getEntry(file);
            if (entry == null) continue;
            try (InputStream in = jar.getInputStream(entry)) {
                model = ClassFile.of().parse(in.readAllBytes());
            }
            break;
        }
        this.models.put(name, model);
        return model;
    }
}
