import com.ishland.flowsched.scheduler.Cancellable;
import com.ishland.flowsched.scheduler.ExceptionHandlingAction;
import com.ishland.flowsched.scheduler.ItemHolder;
import com.ishland.flowsched.scheduler.ItemStatus;
import com.ishland.flowsched.scheduler.ItemTicket;
import com.ishland.flowsched.scheduler.KeyStatusPair;
import com.ishland.flowsched.scheduler.StatusAdvancingScheduler;
import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.subjects.CompletableSubject;

import java.util.ArrayDeque;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;

public final class DependencyCycles extends StatusAdvancingScheduler<DependencyCycles.Key, Void, DependencyCycles.Context, Void> {
    enum Key { ROOT, NEIGHBOR, SUPPORT }

    record Context(DependencyCycles scheduler, Key key) {}

    enum Level implements ItemStatus<Key, Void, Context> {
        OFF, BASE, FULL, READY;

        private static final Level[] ALL = values();
        private static final KeyStatusPair<Key, Void, Context>[] NONE = dependencies();
        private static final KeyStatusPair<Key, Void, Context> NEIGHBOR_BASE = new KeyStatusPair<>(Key.NEIGHBOR, BASE);
        private static final KeyStatusPair<Key, Void, Context> NEIGHBOR_FULL = new KeyStatusPair<>(Key.NEIGHBOR, FULL);
        private static final KeyStatusPair<Key, Void, Context> SUPPORT_BASE = new KeyStatusPair<>(Key.SUPPORT, BASE);
        private static final KeyStatusPair<Key, Void, Context>[] ROOT_FULL = dependencies(NEIGHBOR_BASE);
        private static final KeyStatusPair<Key, Void, Context>[] ROOT_READY = dependencies(NEIGHBOR_BASE, NEIGHBOR_FULL);
        private static final KeyStatusPair<Key, Void, Context>[] ROOT_READY_BUILD = dependencies(NEIGHBOR_BASE, NEIGHBOR_FULL, SUPPORT_BASE);
        private static final KeyStatusPair<Key, Void, Context>[] NEIGHBOR_FULL_BUILD = dependencies(SUPPORT_BASE);

        @SafeVarargs
        private static KeyStatusPair<Key, Void, Context>[] dependencies(KeyStatusPair<Key, Void, Context>... pairs) {
            return pairs;
        }

        @Override public Level[] getAllStatuses() { return ALL; }
        @Override public Completable postUpgradeToThis(Context context) { return Completable.complete(); }
        @Override public Completable preDowngradeFromThis(Context context, Cancellable cancel) { return Completable.complete(); }
        @Override public Completable downgradeFromThis(Context context, Cancellable cancel) { return Completable.complete(); }

        @Override
        public Completable upgradeToThis(Context context, Cancellable cancel) {
            return context.scheduler.upgrade(context.key, this, cancel);
        }

        @Override
        public KeyStatusPair<Key, Void, Context>[] getDependencies(ItemHolder<Key, Void, Context, ?> holder) {
            // SUPPORT is needed by two builds, but neither completed status retains it.
            boolean building = holder.getStatus().ordinal() < ordinal();
            if (holder.getKey() == Key.ROOT) {
                if (this == FULL) return ROOT_FULL;
                if (this == READY) return building ? ROOT_READY_BUILD : ROOT_READY;
            }
            if (holder.getKey() == Key.NEIGHBOR && this == FULL && building) return NEIGHBOR_FULL_BUILD;
            return NONE;
        }
    }

    private record Promotion(Key key, Level level, CompletableSubject completion) {}

    private static final int ROUNDS = 128;
    private static final Object WITHDRAWN_SOURCE = new Object();
    private final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
    private Promotion nextPromotion;
    private Throwable transactionFailure;
    private int withdrawnCallbacks;
    private int readyCallbacks;

    @Override protected Executor getBackgroundExecutor() { return tasks::addLast; }
    @Override protected Level getUnloadedStatus() { return Level.OFF; }

    @Override
    protected Context makeContext(ItemHolder<Key, Void, Context, Void> holder, ItemStatus<Key, Void, Context> status,
                                  KeyStatusPair<Key, Void, Context>[] dependencies, boolean upgrade) {
        return new Context(this, holder.getKey());
    }

    @Override
    protected ExceptionHandlingAction handleTransactionException(ItemHolder<Key, Void, Context, Void> holder,
            ItemStatus<Key, Void, Context> status, boolean upgrade, Throwable problem) {
        if (transactionFailure == null) transactionFailure = problem;
        return ExceptionHandlingAction.MARK_BROKEN;
    }

    private CompletableSubject holdPromotion(Key key, Level level) {
        var completion = CompletableSubject.create();
        nextPromotion = new Promotion(key, level, completion);
        return completion;
    }

    private Completable upgrade(Key key, Level level, Cancellable cancel) {
        var gate = nextPromotion;
        if (gate == null || gate.key != key || gate.level != level) return Completable.complete();
        nextPromotion = null;
        cancel.setup(() -> gate.completion.onError(new CancellationException("promotion withdrawn")));
        return gate.completion;
    }

    private void runUntil(BooleanSupplier done, String checkpoint) {
        for (int steps = 0; !done.getAsBoolean(); steps++) {
            if (steps == 4096 || tasks.isEmpty()) throw new AssertionError("did not reach " + checkpoint);
            tasks.removeFirst().run();
            if (transactionFailure != null) throw new AssertionError("unexpected transaction failure", transactionFailure);
        }
    }

    private void drain() {
        runUntil(tasks::isEmpty, "executor quiescence");
    }

    private static void pending(CompletableFuture<Void> future, String name) {
        if (future.isDone()) throw new AssertionError(name + " completed too early");
    }

    private static void succeeded(CompletableFuture<Void> future, String name) {
        if (!future.isDone()) throw new AssertionError(name + " was stranded");
        try {
            future.join();
        } catch (CompletionException failure) {
            throw new AssertionError(name + " failed", failure.getCause());
        }
    }

    private static void unloaded(CompletableFuture<Void> future, String name) {
        if (!future.isDone()) throw new AssertionError(name + " was stranded");
        try {
            future.join();
        } catch (CompletionException failure) {
            if (failure.getCause() == ItemHolder.UNLOADED_EXCEPTION) return;
            throw new AssertionError(name + " failed for the wrong reason", failure.getCause());
        }
        throw new AssertionError(name + " succeeded after withdrawal");
    }

    private ItemHolder<Key, Void, Context, Void> at(Key key, Level current, Level target, boolean busy) {
        var holder = getHolder(key);
        if (holder == null) throw new AssertionError(key + " disappeared");
        if (holder.getStatus() != current || holder.getTargetStatus() != target || holder.isBusy() != busy) {
            throw new AssertionError(key + ": expected " + current + " -> " + target + ", busy=" + busy
                    + "; was " + holder.getStatus() + " -> " + holder.getTargetStatus() + ", busy=" + holder.isBusy());
        }
        return holder;
    }

    private void settled(Key key, Level level) {
        succeeded(at(key, level, level, false).getFutureForStatus(level), key + " " + level);
    }

    private void absent(Key key) {
        if (getHolder(key) != null) throw new AssertionError(key + " leaked");
    }

    private void noHolders() {
        if (itemCount() != 0) throw new AssertionError("holders leaked: " + itemCount());
    }

    private void cancelWhileWaitingForDependency() {
        var gate = holdPromotion(Key.NEIGHBOR, Level.FULL);
        var root = addTicket(Key.ROOT, Level.READY, () -> withdrawnCallbacks++);
        var rootReady = root.getFutureForStatus(Level.READY);
        drain();

        if (!gate.hasObservers()) throw new AssertionError("neighbor promotion never started");
        var neighbor = at(Key.NEIGHBOR, Level.BASE, Level.FULL, true);
        var neighborFull = neighbor.getFutureForStatus(Level.FULL);
        var neighborIdle = neighbor.getOpFuture();
        var rootIdle = at(Key.ROOT, Level.FULL, Level.READY, true).getOpFuture();
        pending(rootReady, "dependent READY");
        pending(neighborFull, "neighbor FULL");
        pending(rootIdle, "dependent idle");
        pending(neighborIdle, "neighbor idle");
        settled(Key.SUPPORT, Level.BASE);

        removeTicket(Key.ROOT, Level.READY);
        drain();
        if (!(gate.getThrowable() instanceof CancellationException)) throw new AssertionError("neighbor promotion was not cancelled");
        unloaded(rootReady, "withdrawn dependent READY");
        unloaded(neighborFull, "withdrawn neighbor FULL");
        succeeded(rootIdle, "dependent idle after cancellation");
        succeeded(neighborIdle, "neighbor idle after cancellation");
        if (withdrawnCallbacks != 0) throw new AssertionError("withdrawn callback ran");
        settled(Key.ROOT, Level.FULL);
        settled(Key.NEIGHBOR, Level.BASE);
        absent(Key.SUPPORT);
    }

    private void replaceTicketDuringPromotion(int completedBefore) {
        var gate = holdPromotion(Key.ROOT, Level.READY);
        var root = addTicket(Key.ROOT, WITHDRAWN_SOURCE, Level.READY, () -> withdrawnCallbacks++);
        var firstWaiter = root.getFutureForStatus(Level.READY);
        drain();

        if (!gate.hasObservers()) throw new AssertionError("root promotion never started");
        var idle = at(Key.ROOT, Level.FULL, Level.READY, true).getOpFuture();
        pending(idle, "root idle during promotion");
        settled(Key.NEIGHBOR, Level.FULL);
        settled(Key.SUPPORT, Level.BASE);

        var secondWaiter = addTicket(Key.ROOT, Level.READY, () -> readyCallbacks++).getFutureForStatus(Level.READY);
        removeTicket(Key.ROOT, ItemTicket.TicketType.EXTERNAL, WITHDRAWN_SOURCE, Level.READY);
        drain();
        at(Key.ROOT, Level.FULL, Level.READY, true);
        pending(firstWaiter, "first READY waiter");
        pending(secondWaiter, "second READY waiter");
        if (readyCallbacks != completedBefore || withdrawnCallbacks != 0) throw new AssertionError("callback ran during promotion");

        gate.onComplete();
        drain();
        succeeded(firstWaiter, "first READY waiter");
        succeeded(secondWaiter, "second READY waiter");
        succeeded(idle, "root idle after promotion");
        if (readyCallbacks != completedBefore + 1 || withdrawnCallbacks != 0) throw new AssertionError("incorrect callbacks after promotion");
        settled(Key.ROOT, Level.READY);
        settled(Key.NEIGHBOR, Level.FULL);
        absent(Key.SUPPORT);
    }

    private void layeredCycles() {
        var base = addTicket(Key.ROOT, Level.BASE, null).getFutureForStatus(Level.BASE);
        drain();
        succeeded(base, "initial ROOT BASE");
        for (int round = 0; round < ROUNDS; round++) {
            var full = addTicket(Key.ROOT, Level.FULL, null).getFutureForStatus(Level.FULL);
            pending(full, "requested ROOT FULL");
            drain();
            succeeded(full, "requested ROOT FULL");
            settled(Key.ROOT, Level.FULL);
            settled(Key.NEIGHBOR, Level.BASE);
            cancelWhileWaitingForDependency();
            replaceTicketDuringPromotion(round);

            removeTicket(Key.ROOT, Level.READY);
            drain();
            settled(Key.ROOT, Level.FULL);
            settled(Key.NEIGHBOR, Level.BASE);
            removeTicket(Key.ROOT, Level.FULL);
            drain();
            settled(Key.ROOT, Level.BASE);
            absent(Key.NEIGHBOR);
            absent(Key.SUPPORT);
        }
        removeTicket(Key.ROOT, Level.BASE);
        drain();
        noHolders();
    }

    private void addOnDisappearance() {
        var old = addTicket(Key.ROOT, Level.FULL, null);
        var oldFull = old.getFutureForStatus(Level.FULL);
        drain();
        succeeded(oldFull, "original holder FULL");
        settled(Key.NEIGHBOR, Level.BASE);

        var abandoned = addTicket(Key.ROOT, Level.READY, () -> withdrawnCallbacks++).getFutureForStatus(Level.READY);
        pending(abandoned, "original holder READY");
        removeTicket(Key.ROOT, Level.READY);
        removeTicket(Key.ROOT, Level.FULL);
        runUntil(() -> getHolder(Key.ROOT) == null, "original holder disappearance");

        // Add as soon as the old root disappears, before draining the rest of the graph.
        var fresh = addTicket(Key.ROOT, Level.READY, () -> readyCallbacks++).getFutureForStatus(Level.READY);
        pending(fresh, "replacement holder READY");
        drain();
        unloaded(abandoned, "original holder READY");
        succeeded(fresh, "replacement holder READY");
        if (readyCallbacks != 1 || withdrawnCallbacks != 0) throw new AssertionError("incorrect callbacks across disappearance");
        settled(Key.ROOT, Level.READY);
        settled(Key.NEIGHBOR, Level.FULL);
        absent(Key.SUPPORT);

        removeTicket(Key.ROOT, Level.READY);
        drain();
        noHolders();
    }

    public static void main(String[] args) {
        new DependencyCycles().layeredCycles();
        new DependencyCycles().addOnDisappearance();
        System.out.println(ROUNDS + " dependency cycles and immediate re-add passed; no holders or waiters left");
    }
}
