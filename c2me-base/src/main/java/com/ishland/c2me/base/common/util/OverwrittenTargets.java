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

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;
import org.spongepowered.asm.util.Annotations;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * Leaves out a shortcut of ours whose injection target another mod's mixin has overwritten. Mixin refuses to
 * inject into such a method, or a captured local is no longer there, and the game would not start. No require
 * count prevents that.
 * <p>
 * Only standalone shortcuts which add no interface can be left out. The three light padding hooks in the
 * chunk system form one such mixin; the rest of the rewrite must stay together.
 */
final class OverwrittenTargets {
    private static final Logger LOGGER = LoggerFactory.getLogger("C2ME Worldgen");
    private static final String OURS = "com.ishland.c2me.";
    private static final String SHORTCUTS = "com.ishland.c2me.opts.";
    private static final String WRAP_METHOD = "Lcom/llamalad7/mixinextras/injector/wrapmethod/WrapMethod;";

    private record Replacement(String method, String desc, String mixin) {}

    private OverwrittenTargets() {}

    private static boolean optional(IMixinInfo mixin) {
        String name = mixin.getClassName();
        return name.startsWith(SHORTCUTS) || name.equals("com.ishland.c2me.rewrites.chunksystem.mixin.fixes.MixinLightStorage");
    }

    /** Call before the mixins of the context are applied. */
    static void leaveOut(ITargetClassContext context) {
        final Set<IMixinInfo> mixins = mixins(context);
        if (mixins == null || mixins.stream().noneMatch(OverwrittenTargets::optional)) return;

        final ClassNode target = context.getClassNode();
        final List<Replacement> replaced = new ArrayList<>(0);
        for (IMixinInfo mixin : mixins) {
            if (mixin.getClassName().startsWith(OURS)) continue;
            for (MethodNode method : mixin.getClassNode(ClassReader.SKIP_CODE).methods) {
                if (overwrites(method, target)) {
                    replaced.add(new Replacement(method.name, method.desc, mixin.getClassName()));
                }
            }
        }
        if (replaced.isEmpty()) return;

        for (Iterator<IMixinInfo> iterator = mixins.iterator(); iterator.hasNext(); ) {
            final IMixinInfo mixin = iterator.next();
            if (!optional(mixin)) continue;
            final ClassNode node = mixin.getClassNode(ClassReader.SKIP_CODE);
            if (!node.interfaces.isEmpty()) continue;
            final Replacement replacement = injectsInto(node, replaced);
            if (replacement == null) continue;
            iterator.remove();
            LOGGER.info("Using vanilla code where {} is involved, {} is replaced by {}, not applying {}",
                    target.name.replace('/', '.'), replacement.method(), replacement.mixin(), mixin.getClassName());
        }
    }

    @SuppressWarnings("unchecked")
    private static Set<IMixinInfo> mixins(ITargetClassContext context) {
        try {
            final Field field = context.getClass().getDeclaredField("mixins");
            field.setAccessible(true);
            return (Set<IMixinInfo>) field.get(context);
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.warn("Cannot leave out shortcuts for methods other mods replace", e);
            return null;
        }
    }

    private static boolean overwrites(MethodNode method, ClassNode target) {
        if (Annotations.getVisible(method, Overwrite.class) != null) return true;
        // A method without any mixin role also replaces the target method of the same signature.
        if (method.name.startsWith("<")
                || (method.access & (Opcodes.ACC_SYNTHETIC | Opcodes.ACC_BRIDGE | Opcodes.ACC_ABSTRACT)) != 0) {
            return false;
        }
        if (method.visibleAnnotations != null) {
            for (AnnotationNode annotation : method.visibleAnnotations) {
                if (annotation.desc.startsWith("Lorg/spongepowered/") || annotation.desc.startsWith("Lcom/llamalad7/")) {
                    return false;
                }
            }
        }
        for (MethodNode original : target.methods) {
            if (original.name.equals(method.name) && original.desc.equals(method.desc)) return true;
        }
        return false;
    }

    // WrapMethod is not concerned: it takes whatever body the method has.
    private static Replacement injectsInto(ClassNode mixin, List<Replacement> replaced) {
        for (MethodNode handler : mixin.methods) {
            if (handler.visibleAnnotations == null) continue;
            for (AnnotationNode visible : handler.visibleAnnotations) {
                final AnnotationNode annotation = unwrap(visible);
                if (annotation.desc.equals(WRAP_METHOD)
                        || !(Annotations.getValue(annotation, "method") instanceof List<?> selectors)) {
                    continue;
                }
                for (Object selector : selectors) {
                    for (Replacement replacement : replaced) {
                        if (selects((String) selector, replacement)) return replacement;
                    }
                }
            }
        }
        return null;
    }

    // MixinExtras has by now put an injector which captures locals inside an annotation of its own.
    private static AnnotationNode unwrap(AnnotationNode annotation) {
        return Annotations.getValue(annotation, "original") instanceof AnnotationNode original ? original : annotation;
    }

    private static boolean selects(String selector, Replacement replacement) {
        // Drop an owner written as Lpackage/Class; before the name.
        final int paren = selector.indexOf('(');
        final int owner = selector.lastIndexOf(';', paren < 0 ? selector.length() : paren);
        final String member = selector.substring(owner + 1);
        return member.equals(replacement.method()) || member.equals(replacement.method() + replacement.desc());
    }
}
