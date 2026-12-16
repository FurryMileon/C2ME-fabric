// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.climate;

import net.minecraft.world.level.biome.Climate;

import java.lang.invoke.LambdaMetafactory;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;

import static java.lang.invoke.MethodType.methodType;

public final class ClimateTreeAccess {
    public static final Object DEFAULT_METRIC;

    private static final Class<?> LEAF;
    private static final Class<?> SUB_TREE;
    private static final MethodHandle PARAMETERS;
    private static final MethodHandle CHILDREN;
    private static final MethodHandle VALUE;

    static {
        try {
            // These nested types aren't accessible to javac against the vanilla jars.
            String climate = Climate.class.getName();
            ClassLoader loader = Climate.class.getClassLoader();
            Class<?> node = Class.forName(climate + "$RTree$Node", false, loader);
            LEAF = Class.forName(climate + "$RTree$Leaf", false, loader);
            SUB_TREE = Class.forName(climate + "$RTree$SubTree", false, loader);
            Class<?> metric = Class.forName(climate + "$DistanceMetric", false, loader);

            MethodHandles.Lookup lookup = MethodHandles.lookup();
            PARAMETERS = MethodHandles.privateLookupIn(node, lookup)
                    .findGetter(node, "parameterSpace", Climate.Parameter[].class)
                    .asType(methodType(Climate.Parameter[].class, Object.class));
            CHILDREN = MethodHandles.privateLookupIn(SUB_TREE, lookup)
                    .findGetter(SUB_TREE, "children", node.arrayType())
                    .asType(methodType(Object[].class, Object.class));
            VALUE = MethodHandles.privateLookupIn(LEAF, lookup)
                    .findGetter(LEAF, "value", Object.class)
                    .asType(methodType(Object.class, Object.class));

            // A distinguished, stateless Node::distance instance. If a caller wraps it or
            // the point/tree is outside the packed domain, the vanilla callback still works.
            MethodHandles.Lookup caller = MethodHandles.privateLookupIn(Climate.ParameterList.class, lookup);
            MethodHandle distance = caller.findVirtual(node, "distance", methodType(long.class, long[].class));
            var signature = methodType(long.class, node, long[].class);
            DEFAULT_METRIC = (Object) LambdaMetafactory.metafactory(caller, "distance", methodType(metric),
                    signature, distance, signature).getTarget().asType(methodType(Object.class)).invokeExact();
        } catch (Throwable e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private ClimateTreeAccess() {
    }

    static boolean isLeaf(Object node) {
        return node.getClass() == LEAF;
    }

    static boolean isBranch(Object node) {
        return node.getClass() == SUB_TREE;
    }

    static Climate.Parameter[] parameters(Object node) {
        try {
            return (Climate.Parameter[]) PARAMETERS.invokeExact(node);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new AssertionError(e);
        }
    }

    static Object[] children(Object branch) {
        try {
            return (Object[]) CHILDREN.invokeExact(branch);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new AssertionError(e);
        }
    }

    public static Object value(Object leaf) {
        try {
            return (Object) VALUE.invokeExact(leaf);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new AssertionError(e);
        }
    }
}
