/*
 * SPDX-License-Identifier: LGPL-3.0-only
 *
 * This file is a part of Concurrent Chunk Management Engine,
 * a mod designed to improve the chunk performance of Minecraft.
 *
 * Copyright (c) 2021-2026 ishland
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation, version 3 only.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.ishland.c2me.base.common.util;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.mixin.transformer.ext.Extensions;
import org.spongepowered.asm.mixin.transformer.ext.IExtension;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;
import org.spongepowered.asm.util.Annotations;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Looks at every class after all mixins have been applied to it, and notes which of the methods it had before
 * now run code of which mixin. That is what happened, not what annotations asked for, so selectors, refmaps and
 * overwrites without an annotation need no interpretation.
 * <p>
 * A method counts when a mixin replaced it, or when it calls a method a mixin added, directly or through lambdas
 * and generated methods. Its body counts as changed unless all that code is reached through a
 * {@code @WrapMethod} handler, which leaves the method as it was to be called from there. Not seen: other
 * bytecode transformers and code that only writes a field.
 */
public final class MixinObserver implements IExtension {
    /**
     * @param changed    mixin name -> names of the methods that run its code
     * @param inside     mixin name -> those of them whose own body it changed, not only wrapped
     * @param replaced   name and descriptor of the original methods a mixin replaced
     * @param interfaces binary names of the interfaces the class had by itself
     */
    record Observed(Map<String, Set<String>> changed, Map<String, Set<String>> inside, Set<String> replaced,
                    Set<String> interfaces) {}

    private record Original(Map<String, Boolean> synthetic, List<String> interfaces) {}

    // A method reached from a mixin's code, and whether only through a wrapper.
    private record Reached(String method, boolean wrapped) {}

    private static final Map<String, Observed> OBSERVED = new ConcurrentHashMap<>();
    private static boolean installed;

    private final Map<String, Original> pending = new ConcurrentHashMap<>();

    private MixinObserver() {}

    /** Call while mixin configs are being loaded, before any class they target. */
    public static synchronized void install() {
        if (installed) return;
        installed = true;
        if (MixinEnvironment.getCurrentEnvironment().getActiveTransformer() instanceof IMixinTransformer transformer
                && transformer.getExtensions() instanceof Extensions extensions) {
            extensions.add(new MixinObserver());
        } else {
            LoggerFactory.getLogger("C2ME Worldgen")
                    .warn("Cannot observe mixins, shortcuts for classes that have any stay off");
        }
    }

    /** Null if the class has not been observed. */
    static Observed get(Class<?> type) {
        return OBSERVED.get(type.getName());
    }

    @Override
    public boolean checkActive(MixinEnvironment environment) {
        return true;
    }

    @Override
    public void preApply(ITargetClassContext context) {
        final ClassNode node = context.getClassNode();
        final Map<String, Boolean> methods = new HashMap<>(node.methods.size() * 2);
        for (MethodNode method : node.methods) {
            methods.put(method.name + method.desc,
                    (method.access & (Opcodes.ACC_SYNTHETIC | Opcodes.ACC_BRIDGE)) == Opcodes.ACC_SYNTHETIC);
        }
        this.pending.put(node.name, new Original(methods, List.copyOf(node.interfaces)));
        OverwrittenTargets.leaveOut(context);
    }

    @Override
    public void postApply(ITargetClassContext context) {
    }

    // Unlike postApply, this runs after the extensions of MixinExtras have applied their injectors.
    @Override
    public void export(MixinEnvironment environment, String name, boolean force, ClassNode node) {
        final Original original = this.pending.remove(node.name);
        if (original == null) return;

        final Map<String, String> merged = new HashMap<>(); // name and descriptor -> mixin
        for (MethodNode method : node.methods) {
            final var annotation = Annotations.getVisible(method, MixinMerged.class);
            if (annotation != null) merged.put(method.name + method.desc, Annotations.getValue(annotation, "mixin"));
        }
        if (merged.isEmpty() && node.interfaces.equals(original.interfaces())) return;

        final Map<String, List<MethodNode>> callers = callers(node, merged.keySet(), original.synthetic());
        final Map<String, Set<String>> changed = new HashMap<>();
        final Map<String, Set<String>> inside = new HashMap<>();
        final Set<String> replaced = new HashSet<>();
        for (MethodNode method : node.methods) {
            final String key = method.name + method.desc;
            final String mixin = merged.get(key);
            if (mixin == null) continue;
            final Boolean synthetic = original.synthetic().get(key);
            if (synthetic != null || Annotations.getVisible(method, Overwrite.class) != null) {
                replaced.add(key);
                changed.computeIfAbsent(mixin, _ -> new TreeSet<>()).add(method.name);
                inside.computeIfAbsent(mixin, _ -> new TreeSet<>()).add(method.name);
                if (synthetic == null || !synthetic) continue;
            }
            addCallers(new Reached(key, isWrapper(method.name)), mixin, callers, original.synthetic(), changed, inside);
        }

        final Set<String> interfaces = new HashSet<>(original.interfaces().size() * 2);
        for (String type : original.interfaces()) interfaces.add(type.replace('/', '.'));
        OBSERVED.put(node.name.replace('/', '.'), new Observed(changed, inside, replaced, interfaces));
    }

    // Who refers to the merged methods, and to the methods through which others reach them.
    private static Map<String, List<MethodNode>> callers(ClassNode node, Set<String> merged,
                                                         Map<String, Boolean> original) {
        final Map<String, List<MethodNode>> callers = new HashMap<>();
        for (MethodNode method : node.methods) {
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call && call.owner.equals(node.name)) {
                    addCaller(callers, call.name + call.desc, method, merged, original);
                } else if (instruction instanceof InvokeDynamicInsnNode dynamic) {
                    for (Object argument : dynamic.bsmArgs) {
                        if (argument instanceof Handle handle && handle.getOwner().equals(node.name)) {
                            addCaller(callers, handle.getName() + handle.getDesc(), method, merged, original);
                        }
                    }
                }
            }
        }
        return callers;
    }

    private static void addCaller(Map<String, List<MethodNode>> callers, String callee, MethodNode caller,
                                  Set<String> merged, Map<String, Boolean> original) {
        // Calls of ordinary original methods lead nowhere.
        if (!merged.contains(callee) && Boolean.FALSE.equals(original.get(callee))) return;
        callers.computeIfAbsent(callee, _ -> new ArrayList<>(1)).add(caller);
    }

    // The name MixinExtras leaves on the handler of a WrapMethod.
    private static boolean isWrapper(String name) {
        return name.startsWith("wrapMethod$");
    }

    private static void addCallers(Reached start, String mixin, Map<String, List<MethodNode>> callers,
                                   Map<String, Boolean> original, Map<String, Set<String>> changed,
                                   Map<String, Set<String>> inside) {
        final List<Reached> pending = new ArrayList<>();
        final Set<Reached> seen = new HashSet<>();
        pending.add(start);
        seen.add(start);
        while (!pending.isEmpty()) {
            final Reached callee = pending.removeLast();
            for (MethodNode caller : callers.getOrDefault(callee.method(), List.of())) {
                final String key = caller.name + caller.desc;
                final Reached reached = new Reached(key, callee.wrapped() || isWrapper(caller.name));
                if (!seen.add(reached)) continue;
                changed.computeIfAbsent(mixin, _ -> new TreeSet<>()).add(caller.name);
                if (!reached.wrapped()) inside.computeIfAbsent(mixin, _ -> new TreeSet<>()).add(caller.name);
                // An original method ends the chain unless it is itself only reached from another one.
                final Boolean synthetic = original.get(key);
                if (synthetic == null || synthetic) pending.add(reached);
            }
        }
    }
}
