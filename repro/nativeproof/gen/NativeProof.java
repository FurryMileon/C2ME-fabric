package gen.nativeutil;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicLongArray;

public final class NativeProof {
    public static final int BASE_AREA = 0;
    public static final int LEGACY_AREA = 1;
    public static final int SHIFTED_BASE_AREA = 2;
    public static final int SHIFTED_LEGACY_AREA = 3;

    private static final Path INTERVAL_END = Path.of("interval.end");
    private static final Object LIFECYCLE = new Object();
    private static volatile Run active;
    private static boolean shutdownHookInstalled;

    private NativeProof() {
    }

    public static void begin(Object server) {
        synchronized (LIFECYCLE) {
            if (!shutdownHookInstalled) {
                Runtime.getRuntime().addShutdownHook(new Thread(() -> finish(null, "jvm.shutdown"), "c2me-native-proof"));
                shutdownHookInstalled = true;
            }
            active = new Run(server, !Files.exists(INTERVAL_END));
        }
    }

    public static void record(int kind) {
        Run run = active;
        if (run != null) {
            run.calls.getAndIncrement(kind);
        }
    }

    public static void afterTick(Object server) {
        Run run = active;
        if (run == null || run.server != server) {
            return;
        }
        if (!Files.exists(INTERVAL_END)) {
            run.endArmed = true;
        } else if (run.endArmed) {
            finish(run, "interval.end");
        }
    }

    public static void stopped(Object server) {
        Run run = active;
        if (run != null && run.server == server) {
            finish(run, "server.stop");
        }
    }

    private static void finish(Run expected, String end) {
        synchronized (LIFECYCLE) {
            Run run = active;
            // The shutdown hook finishes whichever server run is still active.
            if (run == null || (expected != null && run != expected)) {
                return;
            }
            active = null;
            // All prior wrapper returns are counted. A callback racing the report has a per-counter cutoff.
            long base = run.calls.get(BASE_AREA);
            long legacy = run.calls.get(LEGACY_AREA);
            long shiftedBase = run.calls.get(SHIFTED_BASE_AREA);
            long shiftedLegacy = run.calls.get(SHIFTED_LEGACY_AREA);
            System.out.println("NATIVE_PROOF scope=server-run end=" + end + " native=" + nativeState()
                    + " base_area=" + base + " legacy_area=" + legacy + " shifted=" + (shiftedBase + shiftedLegacy)
                    + " shifted_base_area=" + shiftedBase + " shifted_legacy_area=" + shiftedLegacy);
        }
    }

    private static String nativeState() {
        try {
            // C2ME's entry point checks the opt-out before touching NativeLoader. Never probe Bindings or NativeLoader.
            Class<?> module = Class.forName("com.ishland.c2me.opts.natives_math.ModuleEntryPoint", false,
                    NativeProof.class.getClassLoader());
            var enabled = module.getDeclaredField("enabled");
            return enabled.trySetAccessible() ? (enabled.getBoolean(null) ? "enabled" : "disabled") : "unknown";
        } catch (ClassNotFoundException e) {
            return "absent";
        } catch (ReflectiveOperationException | LinkageError e) {
            return "unknown";
        }
    }

    private static final class Run {
        final Object server;
        final AtomicLongArray calls = new AtomicLongArray(4);
        // Server-thread only. A marker left by an earlier run must disappear before it can end this one.
        boolean endArmed;

        Run(Object server, boolean endArmed) {
            this.server = server;
            this.endArmed = endArmed;
        }
    }
}
