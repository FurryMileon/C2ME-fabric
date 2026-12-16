package gen.flowprobe;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.server.Bootstrap;

public final class FlowProbe {
    private enum Counter {
        FLUSH_CALLS, FLUSH_LISTS, FLUSH_SENTINEL_SLOTS, FLUSH_REAL_SLOTS,
        DOWNGRADE_SENTINEL_SLOTS, DOWNGRADE_REAL_SLOTS, STATUS_UPGRADES, STATUS_DOWNGRADES, HOLDER_RELEASES
    }

    private enum Phase {
        BEFORE_INTERVAL, INTERVAL, AFTER_INTERVAL, SERVER_STOP;

        private final LongAdder[] counts = new LongAdder[Counter.values().length];

        Phase() {
            for (int i = 0; i < counts.length; i++) counts[i] = new LongAdder();
        }
    }

    private static final AtomicReference<Phase> phase = new AtomicReference<>(Phase.BEFORE_INTERVAL);
    private static volatile boolean intervalStarted, intervalEnded, stopServerReturned;

    private FlowProbe() {
    }

    public static void installReport() {
        Runtime.getRuntime().addShutdownHook(Thread.ofPlatform().name("flowprobe-report").unstarted(FlowProbe::report));
    }

    private static void record(Counter counter) {
        phase.get().counts[counter.ordinal()].increment();
    }

    public static void flushCall() { record(Counter.FLUSH_CALLS); }
    public static void flushList() { record(Counter.FLUSH_LISTS); }
    public static void upgrade() { record(Counter.STATUS_UPGRADES); }
    public static void downgrade() { record(Counter.STATUS_DOWNGRADES); }
    public static void release() { record(Counter.HOLDER_RELEASES); }

    public static void flushSlot(Object oldFuture, Object sentinel) {
        record(oldFuture == sentinel ? Counter.FLUSH_SENTINEL_SLOTS : Counter.FLUSH_REAL_SLOTS);
    }

    public static void downgradeSlot(Object oldFuture, Object sentinel) {
        record(oldFuture == sentinel ? Counter.DOWNGRADE_SENTINEL_SLOTS : Counter.DOWNGRADE_REAL_SLOTS);
    }

    public static void intervalStart() {
        intervalStarted = phase.compareAndSet(Phase.BEFORE_INTERVAL, Phase.INTERVAL);
    }

    public static void intervalEnd() {
        intervalEnded = phase.compareAndSet(Phase.INTERVAL, Phase.AFTER_INTERVAL);
    }

    public static void serverStopping() {
        phase.set(Phase.SERVER_STOP);
    }

    public static void serverStopped() {
        stopServerReturned = true;
    }

    private static void report() {
        StringBuilder rows = new StringBuilder("FLOWPROBE_META\tinterval_started=").append(intervalStarted)
                .append("\tinterval_ended=").append(intervalEnded)
                .append("\tstop_server_returned=").append(stopServerReturned)
                .append("\nFLOWPROBE\tphase");
        for (Counter counter : Counter.values()) rows.append('\t').append(counter.name().toLowerCase(Locale.ROOT));
        for (Phase bucket : Phase.values()) {
            rows.append("\nFLOWPROBE\t").append(bucket.name().toLowerCase(Locale.ROOT));
            for (LongAdder count : bucket.counts) rows.append('\t').append(count.sum());
        }
        // Bypass Minecraft's wrapped stdout: the logging backend may already be stopping.
        Bootstrap.realStdoutPrintln(rows.toString());
    }
}
