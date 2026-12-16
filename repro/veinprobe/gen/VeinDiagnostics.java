package gen.veinutil;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.StringJoiner;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.OreVeinRule;
import net.minecraft.world.level.levelgen.synth.Noise;
import net.minecraft.world.level.levelgen.synth.NoiseStack;

final class VeinDiagnostics {
    private VeinDiagnostics() {}

    static void graph(RandomState state, MaterialRule copper, MaterialRule iron) throws ReflectiveOperationException {
        var seen = new IdentityHashMap<Object, String>();
        ruleGraph(state, "copper", copper, seen);
        ruleGraph(state, "iron", iron, seen);
    }

    private static void ruleGraph(RandomState state, String name, MaterialRule rule,
            IdentityHashMap<Object, String> seen) throws ReflectiveOperationException {
        if (rule instanceof OreVeinRule ore) {
            describe(name + ".density", state.getSampler(ore.density()), seen);
            describe(name + ".richness", state.getSampler(ore.richness()), seen);
        } else {
            System.out.println("VEIN_PROBE graph " + name + " = " + rule.getClass().getName());
        }
    }

    private static void describe(String path, Object value, IdentityHashMap<Object, String> seen)
            throws ReflectiveOperationException {
        String prefix = "VEIN_PROBE graph " + path + " = ";
        if (value instanceof float[] thresholds) {
            var entries = new StringJoiner(", ", "[", "]");
            for (float threshold : thresholds) entries.add(scalar(threshold));
            System.out.println(prefix + entries);
            return;
        }
        if (value == null || value instanceof Number || value instanceof Boolean || value instanceof Enum<?>
                || value instanceof Character || value instanceof String) {
            System.out.println(prefix + scalar(value));
            return;
        }
        var previous = seen.putIfAbsent(value, path);
        if (previous != null) {
            System.out.println(prefix + "-> " + previous);
            return;
        }
        var type = value.getClass();
        if (value instanceof Object[] entries) {
            System.out.println(prefix + type.getComponentType().getName() + "[" + entries.length + "]");
            for (int i = 0; i < entries.length; i++) describe(path + "[" + i + "]", entries[i], seen);
            return;
        }
        System.out.println(prefix + type.getName());
        if (value instanceof NoiseStack) {
            describe(path + ".layers", field(NoiseStack.class, "layers").get(value), seen);
        } else if (!(value instanceof Noise)) {
            if (type.isRecord()) {
                for (var component : type.getRecordComponents()) {
                    if (!graphType(component.getType())) continue;
                    var accessor = component.getAccessor();
                    accessor.setAccessible(true);
                    describe(path + "." + component.getName(), accessor.invoke(value), seen);
                }
            } else {
                for (Class<?> owner = type; owner != Object.class; owner = owner.getSuperclass()) {
                    for (var field : owner.getDeclaredFields()) {
                        if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic() || !graphType(field.getType())) continue;
                        field.setAccessible(true);
                        describe(path + "." + field.getName(), field.get(value), seen);
                    }
                }
            }
        }
    }

    private static boolean graphType(Class<?> type) {
        return type.isPrimitive() || type.isEnum() || type == String.class || type == float[].class
                || DensitySampler.class.isAssignableFrom(type) || Noise.class.isAssignableFrom(type)
                || type.isArray() && DensitySampler.class.isAssignableFrom(type.getComponentType());
    }

    private static String scalar(Object value) {
        return switch (value) {
            case Float f -> f + " [0x" + HexFormat.of().toHexDigits(Float.floatToRawIntBits(f)) + "]";
            case Double d -> d + " [0x" + HexFormat.of().toHexDigits(Double.doubleToRawLongBits(d)) + "]";
            case null, default -> String.valueOf(value);
        };
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        var field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    static final class Prefills {
        private final Field getters;
        private final Field buffer;
        private final Map<String, Totals> groups = new LinkedHashMap<>();
        private final IdentityHashMap<DensityBuffer, Boolean> seen = new IdentityHashMap<>();

        Prefills() throws ReflectiveOperationException {
            getters = field(MaterialRuleContext.class, "densityGetterCache");
            buffer = field(Class.forName(MaterialRuleContext.class.getName() + "$PrefillableDensityGetter"),
                    "prefillBuffer");
        }

        void observe(String group, MaterialRuleContext context) throws IllegalAccessException {
            var cache = (Map<?, ?>) getters.get(context);
            var totals = groups.computeIfAbsent(group, ignored -> new Totals());
            totals.contexts++;
            totals.getters += cache.size();
            long contextValues = 0;
            for (var getter : cache.values()) {
                var prefill = (DensityBuffer) buffer.get(getter);
                if (prefill != null && seen.put(prefill, Boolean.TRUE) == null) {
                    totals.buffers++;
                    contextValues += prefill.size();
                    totals.maxBufferValues = Math.max(totals.maxBufferValues, prefill.size());
                }
            }
            seen.clear();
            totals.values += contextValues;
            totals.maxContextValues = Math.max(totals.maxContextValues, contextValues);
        }

        void print(long seed) {
            groups.forEach((group, totals) -> System.out.println("VEIN_PROBE profile seed=" + seed + " group=" + group
                    + " contexts=" + totals.contexts + " getters=" + totals.getters + " prefillBuffers=" + totals.buffers
                    + " logicalFloats=" + totals.values + " maxLogicalFloatsPerBuffer=" + totals.maxBufferValues
                    + " maxLogicalFloatsPerContext=" + totals.maxContextValues));
        }

        private static final class Totals {
            private long contexts;
            private long getters;
            private long buffers;
            private long values;
            private int maxBufferValues;
            private long maxContextValues;
        }
    }
}
