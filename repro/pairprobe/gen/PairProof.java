package gen.pairprobe;

import com.ishland.c2me.rewrites.chunksystem.common.ChunkLoadingContext;
import com.ishland.c2me.rewrites.chunksystem.common.ChunkState;
import com.ishland.c2me.rewrites.chunksystem.common.NewChunkStatus;
import com.ishland.flowsched.scheduler.ItemHolder;
import com.ishland.flowsched.scheduler.ItemStatus;
import com.ishland.flowsched.scheduler.KeyStatusPair;
import com.ishland.flowsched.scheduler.ObjectFactory;
import net.minecraft.world.level.ChunkPos;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.Executors;

import static com.ishland.c2me.rewrites.chunksystem.common.NewChunkStatus.BLOCK_TICKING;
import static com.ishland.c2me.rewrites.chunksystem.common.NewChunkStatus.DISK;
import static com.ishland.c2me.rewrites.chunksystem.common.NewChunkStatus.ENTITY_TICKING;
import static com.ishland.c2me.rewrites.chunksystem.common.NewChunkStatus.SERVER_ACCESSIBLE;
import static java.util.concurrent.TimeUnit.NANOSECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;

public final class PairProof {
    // More distinct keys per status than the proposed 4096 slots, independent of the hash.
    private static final int SIDE = 65;
    private static final int WORKERS = 4;
    private static final long WAIT_SECONDS = 5;

    private PairProof() {}

    public static void run() throws ReflectiveOperationException, InterruptedException, ExecutionException {
        var live = new LiveAccess();
        checkArrayOwnership(live);
        checkBoundaries(live);
        checkStatuses(live);
        checkRetained("tick thread", -1_000_000, 1_000_000, DISK, churn(live, -1_000_000, 1_000_000, DISK));
        checkConcurrent(live);
        System.out.printf("PAIR_PROBE OK statuses=%d pressureKeysPerCaller=%d workers=%d%n",
                NewChunkStatus.ALL_STATUSES.length, SIDE * SIDE, WORKERS);
    }

    private static void checkArrayOwnership(LiveAccess live) throws ReflectiveOperationException {
        var holder = live.holder(-1_875_000, 1_875_000);
        var deltas = new Value[] {
                new Value(1, -1, DISK), new Value(-2, 3, SERVER_ACCESSIBLE), new Value(2, -3, BLOCK_TICKING),
                new Value(1, -1, ENTITY_TICKING), new Value(1, -1, DISK)
        };
        var expected = new Value[] {
                new Value(-1_874_999, 1_874_999, DISK), new Value(-1_875_002, 1_875_003, SERVER_ACCESSIBLE),
                new Value(-1_874_998, 1_874_997, BLOCK_TICKING), new Value(-1_874_999, 1_874_999, ENTITY_TICKING),
                new Value(-1_874_999, 1_874_999, DISK)
        };
        var input = pairs(deltas);
        var first = live.convert(holder, input);
        var second = live.convert(holder, input);
        check("first call", first, expected);
        if (first == second || first == input || second == input) throw failure("nonempty result aliases another array");

        var retained = first[0];
        var replacement = input[4];
        first[0] = null;
        first[1] = replacement;
        check("already-returned array after mutation", second, expected);
        var freshInput = pairs(deltas);
        var third = live.convert(live.holder(-1_875_000, 1_875_000), freshInput);
        check("fresh holder and offsets after mutation", third, expected);
        var shiftedInput = pairs(
                new Value(-1, -3, DISK), new Value(-4, 1, SERVER_ACCESSIBLE), new Value(0, -5, BLOCK_TICKING),
                new Value(-1, -3, ENTITY_TICKING), new Value(-1, -3, DISK));
        var fourth = live.convert(live.holder(-1_874_998, 1_875_002), shiftedInput);
        check("same destinations with different origin and offsets", fourth, expected);
        if (third == first || third == second || third == freshInput || fourth == first || fourth == second
                || fourth == third || fourth == shiftedInput) throw failure("later call did not return its own array");
        check("first caller's input", input, deltas);
        if (first[0] != null || first[1] != replacement) throw failure("later call overwrote the mutated array");
        checkPair("pair retained from mutated slot", 0, retained, -1_874_999, 1_874_999, DISK);

        // The baseline may share empty arrays; callers have no element to mutate in those.
        check("empty input", live.convert(holder, pairs()));
        check("empty input with fresh holder", live.convert(live.holder(0, 0), pairs()));
    }

    private static void checkBoundaries(LiveAccess live) throws ReflectiveOperationException {
        check("int limits and wraparound", live.convert(live.holder(2_147_483_646, -2_147_483_647), pairs(
                new Value(1, -1, DISK), new Value(2, -2, DISK), new Value(-1, 1, DISK),
                new Value(Integer.MIN_VALUE, Integer.MAX_VALUE, DISK))),
                new Value(Integer.MAX_VALUE, Integer.MIN_VALUE, DISK), new Value(Integer.MIN_VALUE, Integer.MAX_VALUE, DISK),
                new Value(2_147_483_645, -2_147_483_646, DISK), new Value(-2, 0, DISK));
        check("zero crossing and wide coordinates", live.convert(live.holder(-1, 1), pairs(
                new Value(1, -1, DISK), new Value(65_537, -1, DISK), new Value(1, -65_537, DISK), new Value(0, -2, DISK))),
                new Value(0, 0, DISK), new Value(65_536, 0, DISK), new Value(0, -65_536, DISK), new Value(-1, -1, DISK));
    }

    private static void checkStatuses(LiveAccess live) throws ReflectiveOperationException {
        var statuses = NewChunkStatus.ALL_STATUSES;
        for (int pass = 0; pass < 2; pass++) {
            var relative = pairArray(statuses.length);
            for (int i = 0; i < relative.length; i++) {
                relative[i] = new KeyStatusPair<>(new ChunkPos(4, -7), statuses[statusIndex(pass, i, statuses.length)]);
            }
            var actual = live.convert(live.holder(-32, 32), relative);
            checkLength("all statuses at one coordinate", actual, statuses.length);
            for (int i = 0; i < actual.length; i++) {
                checkPair("all statuses at one coordinate", i, actual[i], -28, 25,
                        statuses[statusIndex(pass, i, statuses.length)]);
            }
        }
    }

    private static int statusIndex(int pass, int index, int length) {
        return pass == 0 ? index : length - 1 - index;
    }

    private static List<SavedRow> churn(LiveAccess live, int firstX, int firstZ, NewChunkStatus status)
            throws ReflectiveOperationException {
        var rows = new ArrayList<SavedRow>(SIDE);
        for (int row = 0; row < SIDE; row++) {
            int z = firstZ + row;
            int holderX = firstX + row;
            int holderZ = firstZ - row + 11;
            var input = pairArray(SIDE);
            for (int i = 0; i < SIDE; i++) {
                input[i] = new KeyStatusPair<>(new ChunkPos(firstX + i - holderX, z - holderZ), status);
            }
            var actual = live.convert(live.holder(holderX, holderZ), input);
            checkLength("pressure row", actual, SIDE);
            for (int i = 0; i < SIDE; i++) checkPair("pressure row", i, actual[i], firstX + i, z, status);
            rows.add(new SavedRow(actual, actual.clone()));
        }
        return rows;
    }

    private static void checkRetained(String label, int firstX, int firstZ, NewChunkStatus status, List<SavedRow> rows) {
        var slots = label + " retained array";
        var refs = label + " retained pair";
        for (int row = 0; row < SIDE; row++) {
            var saved = rows.get(row);
            for (int i = 0; i < SIDE; i++) {
                checkPair(slots, i, saved.array()[i], firstX + i, firstZ + row, status);
                checkPair(refs, i, saved.pairs()[i], firstX + i, firstZ + row, status);
            }
        }
    }

    private static void checkConcurrent(LiveAccess live) throws InterruptedException, ExecutionException {
        var pool = Executors.newFixedThreadPool(WORKERS, Thread.ofPlatform().daemon().name("pairprobe-", 0).factory());
        var completed = new ExecutorCompletionService<Void>(pool);
        var barrier = new CyclicBarrier(WORKERS);
        long deadline = System.nanoTime() + SECONDS.toNanos(WAIT_SECONDS);
        try {
            for (int id = 0; id < WORKERS; id++) {
                int worker = id;
                completed.submit(() -> {
                    // Callers overlap on both identical and differently tagged destinations.
                    int firstX = -1_000_000 + (worker == 3 ? 65_536 : 0);
                    int firstZ = 1_000_000;
                    var status = worker == 1 ? ENTITY_TICKING : DISK;
                    barrier.await(WAIT_SECONDS, SECONDS);
                    var rows = churn(live, firstX, firstZ, status);
                    barrier.await(WAIT_SECONDS, SECONDS);
                    checkRetained("worker " + worker, firstX, firstZ, status, rows);
                    return null;
                });
            }
            for (int i = 0; i < WORKERS; i++) {
                var result = completed.poll(deadline - System.nanoTime(), NANOSECONDS);
                if (result == null) throw failure("concurrent callers did not complete within " + WAIT_SECONDS + " seconds");
                result.get();
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private static void check(String label, KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>[] actual, Value... expected) {
        checkLength(label, actual, expected.length);
        for (int i = 0; i < expected.length; i++) {
            var want = expected[i];
            checkPair(label, i, actual[i], want.x(), want.z(), want.status());
        }
    }

    private static void checkLength(String label, KeyStatusPair<?, ?, ?>[] actual, int size) {
        if (actual == null || actual.length != size) {
            throw failure(label + ": expected length " + size + ", got " + (actual == null ? "null" : actual.length));
        }
    }

    private static void checkPair(String label, int index, KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext> actual,
                                  int x, int z, NewChunkStatus status) {
        var key = actual == null ? null : actual.key();
        if (key == null || key.x() != x || key.z() != z || actual.status() != status) {
            throw failure(label + "[" + index + "]: expected (" + x + "," + z + ") @ " + status + ", got " + actual);
        }
    }

    private static AssertionError failure(String detail) {
        return new AssertionError("PAIR_PROBE FAIL: " + detail);
    }

    @SuppressWarnings("unchecked")
    private static KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>[] pairArray(int size) {
        return (KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>[]) new KeyStatusPair<?, ?, ?>[size];
    }

    private static KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>[] pairs(Value... values) {
        var pairs = pairArray(values.length);
        for (int i = 0; i < values.length; i++) {
            var value = values[i];
            pairs[i] = new KeyStatusPair<>(new ChunkPos(value.x(), value.z()), value.status());
        }
        return pairs;
    }

    private record Value(int x, int z, NewChunkStatus status) {}

    private record SavedRow(KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>[] array,
                            KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>[] pairs) {}

    private static final class LiveAccess {
        private final Constructor<?> constructor;
        private final Method conversion;
        private final ObjectFactory objects = new ObjectFactory.DefaultObjectFactory();
        // Construct detached real holders: no tickets, task submissions or world writes.
        private final Executor direct = Runnable::run;

        private LiveAccess() throws ReflectiveOperationException {
            constructor = ItemHolder.class.getDeclaredConstructor(ItemStatus.class, Object.class, ObjectFactory.class, Executor.class);
            constructor.setAccessible(true);
            conversion = NewChunkStatus.class.getDeclaredMethod("relativeToAbsoluteDependencies", ItemHolder.class, KeyStatusPair[].class);
            conversion.setAccessible(true);
        }

        @SuppressWarnings("unchecked")
        private ItemHolder<ChunkPos, ChunkState, ChunkLoadingContext, ?> holder(int x, int z) throws ReflectiveOperationException {
            return (ItemHolder<ChunkPos, ChunkState, ChunkLoadingContext, ?>)
                    constructor.newInstance(NewChunkStatus.NEW, new ChunkPos(x, z), objects, direct);
        }

        @SuppressWarnings("unchecked")
        private KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>[] convert(
                ItemHolder<ChunkPos, ChunkState, ChunkLoadingContext, ?> holder,
                KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>[] relative) throws ReflectiveOperationException {
            return (KeyStatusPair<ChunkPos, ChunkState, ChunkLoadingContext>[]) conversion.invoke(null, holder, relative);
        }
    }
}
