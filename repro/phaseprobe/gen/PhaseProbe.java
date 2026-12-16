// SPDX-License-Identifier: LGPL-3.0-only
package gen.phaseprobe;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static gen.phaseprobe.PhaseSite.SITES;

/** A single server-owned measurement window. Only method spans wholly inside it contribute CPU. */
public final class PhaseProbe {
    private static final long EARLY = -1, SKIP = -2;
    private static final int WAITING = 0, ACTIVE = 1, CLOSED = 2;
    private static final ThreadMXBean CPU = ManagementFactory.getThreadMXBean();
    private static final List<Rows> ALL = new ArrayList<>();
    private static final ThreadLocal<Rows> LOCAL = ThreadLocal.withInitial(() -> {
        var rows = new Rows();
        synchronized (ALL) {
            ALL.add(rows);
        }
        return rows;
    });
    private static volatile int state = WAITING;
    private static Window window; // Set and read only by the generation driver.

    private PhaseProbe() { }

    public static void prepare(int edge, int width, int warmup, int count, int x, int z) {
        requireValidTransform();
        if (!CPU.isCurrentThreadCpuTimeSupported()) throw new IllegalStateException("Thread CPU clock unsupported");
        if (!CPU.isThreadCpuTimeEnabled()) CPU.setThreadCpuTimeEnabled(true);
        window = new Window(edge, width, warmup, count, x, z);
    }

    public static void open() {
        if (state != WAITING) throw new IllegalStateException("Repeated phase probe window");
        state = ACTIVE;
    }

    public static void close() {
        if (state != ACTIVE) throw new IllegalStateException("No phase probe window to close");
        state = CLOSED;
    }

    public static long enter(int lane) {
        int observed = state;
        if (observed != ACTIVE) return observed == WAITING ? EARLY : SKIP;
        var rows = LOCAL.get();
        synchronized (rows) {
            long cpu = cpuTime();
            if (state != ACTIVE) return SKIP;
            rows.start[lane]++;
            return cpu;
        }
    }

    public static void finish(int lane, long begin, long position) {
        if (begin == SKIP || state != ACTIVE) return;
        long elapsed = begin == EARLY ? 0 : cpuTime() - begin;
        var rows = LOCAL.get();
        synchronized (rows) {
            // The second gate also rejects CPU sampled after close. The report takes these same locks
            // so that it sees every publication admitted by the last ACTIVE read.
            if (state != ACTIVE) return;
            if (begin == EARLY) {
                rows.left[lane]++;
            } else {
                rows.complete[lane]++;
                rows.nanos[lane] += elapsed;
                if (SITES[lane].position() >= 0) rows.positions(lane, position);
            }
        }
    }

    public static void fail(int lane, long begin) {
        if (begin == SKIP || state != ACTIVE) return;
        var rows = LOCAL.get();
        synchronized (rows) {
            if (state != ACTIVE) return;
            if (begin == EARLY) rows.left[lane]++;
            else rows.failed[lane]++;
        }
    }

    public static void writeReport() throws IOException {
        requireValidTransform();
        var summary = new Total[SITES.length];
        for (int i = 0; i < summary.length; i++) {
            var site = SITES[i];
            if (!Boolean.getBoolean("phaseprobe.woven." + site.lane())) {
                throw new IllegalStateException("No transformed class for phase probe lane " + site.lane());
            }
            summary[i] = new Total(site.position() >= 0);
        }
        synchronized (ALL) {
            for (var rows : ALL) {
                synchronized (rows) {
                    for (int i = 0; i < summary.length; i++) summary[i].add(rows, i);
                }
            }
        }
        var table = new StringBuilder("lane\tmethod\tstarted\tcalls\tcpu_ns_inclusive\tleft\tright\tfailed\tthreads"
                + "\ttarget_calls\tother_calls\ttarget_chunks\tother_chunks\n");
        for (int i = 0; i < summary.length; i++) {
            var site = SITES[i];
            var row = summary[i];
            table.append(site.lane()).append('\t').append(site.owner().substring(site.owner().lastIndexOf('/') + 1))
                    .append('.').append(site.method()).append('\t').append(row.start).append('\t').append(row.complete)
                    .append('\t').append(row.nanos).append('\t').append(row.left).append('\t')
                    .append(row.start - row.complete - row.failed).append('\t').append(row.failed)
                    .append('\t').append(row.threads);
            if (row.positions == null) {
                table.append("\t-\t-\t-\t-\n");
            } else {
                long targetChunks = row.positions.stream().filter(window::contains).count();
                table.append('\t').append(row.targetCalls).append('\t').append(row.complete - row.targetCalls)
                        .append('\t').append(targetChunks).append('\t').append(row.positions.size() - targetChunks).append('\n');
            }
        }
        Files.writeString(Path.of("phase.tsv"), table);
    }

    private static long cpuTime() {
        long result = CPU.getCurrentThreadCpuTime();
        if (result < 0) throw new IllegalStateException("Thread CPU clock unavailable on " + Thread.currentThread());
        return result;
    }

    private static void requireValidTransform() {
        String failure = System.getProperty("phaseprobe.invalid");
        if (failure != null) throw new IllegalStateException("Phase probe: " + failure);
    }

    private record Window(int edge, int width, int warmup, int count, int x, int z) {
        boolean contains(long position) {
            long dx = (long) (int) position - x;
            long dz = (long) (int) (position >>> 32) - z;
            if (dx < 0 || dz < 0 || dx / edge >= width) return false;
            long tile = dz / edge * width + dx / edge;
            return tile >= warmup && tile < count;
        }
    }

    private static final class Rows {
        final long[] start = new long[SITES.length], complete = new long[SITES.length], nanos = new long[SITES.length];
        final long[] left = new long[SITES.length], failed = new long[SITES.length];
        final int[] size = new int[SITES.length];
        final long[][] positions = new long[SITES.length][];

        void positions(int lane, long position) {
            long[] points = positions[lane];
            int n = size[lane];
            if (points == null) positions[lane] = points = new long[64];
            else if (n == points.length) positions[lane] = points = Arrays.copyOf(points, n * 2);
            points[n] = position;
            size[lane] = n + 1;
        }
    }

    private static final class Total {
        long start, complete, nanos, left, failed, threads, targetCalls;
        final Set<Long> positions;

        Total(boolean positioned) {
            positions = positioned ? new HashSet<>() : null;
        }

        void add(Rows r, int lane) {
            start += r.start[lane];
            complete += r.complete[lane];
            nanos += r.nanos[lane];
            left += r.left[lane];
            failed += r.failed[lane];
            if (r.complete[lane] != 0) threads++;
            for (int i = 0; i < r.size[lane]; i++) {
                long position = r.positions[lane][i];
                if (window.contains(position)) targetCalls++;
                positions.add(position);
            }
        }
    }
}
