import com.ishland.c2me.base.common.util.RxJavaUtils;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.plugins.RxJavaPlugins;
import io.reactivex.rxjava3.schedulers.TestScheduler;
import java.lang.management.ManagementFactory;
import java.util.*;
import java.util.concurrent.TimeUnit;

// Run in a fresh, isolated JVM using the actual classes from the revised jar.
public class RetryProbe {
    static final TestScheduler clock = new TestScheduler();
    static volatile Object sink;
    static Single<Integer> policy(Single<Integer> read, int limit, int delay, boolean revised) {
        return revised ? RxJavaUtils.retryWithExponentialBackoff(read, limit, delay)
                : read.retryWhen(RxJavaUtils.retryWithExponentialBackoff(limit, delay));
    }
    static void check(boolean revised, int retries, int delay, int failures, int cancel) {
        var starts = new ArrayList<Long>();
        var causes = new ArrayList<Throwable>();
        long start = clock.now(TimeUnit.MILLISECONDS);
        var read = Single.<Integer>defer(() -> {
            starts.add(clock.now(TimeUnit.MILLISECONDS) - start);
            if (starts.size() > failures) return Single.just(73);
            var cause = new IllegalStateException("attempt " + starts.size());
            causes.add(cause);
            return Single.error(cause);
        });
        var observer = policy(read, retries, delay, revised).test();
        if (cancel >= 0) {
            clock.advanceTimeBy(cancel, TimeUnit.MILLISECONDS);
            observer.dispose();
        }
        clock.advanceTimeBy(10000, TimeUnit.MILLISECONDS);
        var expected = new ArrayList<Long>();
        for (int n = 0; n <= Math.min(failures, retries); n++) {
            long time = ((1L << n) - 1) * delay;
            if (cancel < 0 || time <= cancel) expected.add(time);
        }
        if (!expected.equals(starts)) throw new AssertionError(expected + " vs " + starts);
        if (cancel >= 0) observer.assertNoValues().assertNotComplete().assertNoErrors();
        else if (failures <= retries) observer.assertResult(73);
        else observer.assertError(e -> e instanceof RxJavaUtils.StacklessRuntimeException
                    && Arrays.equals(e.getSuppressed(), causes.toArray()));
    }
    static void fallback(boolean revised) {
        var attempts = new ArrayList<Long>();
        long begin=clock.now(TimeUnit.MILLISECONDS);
        Single<Integer> read=Single.defer(() -> {
            attempts.add(clock.now(TimeUnit.MILLISECONDS)-begin);
            return Single.error(new IllegalStateException());
        });
        var result=policy(read,3,200,revised).onErrorResumeNext(t -> read.retryWhen(
                RxJavaUtils.retryWithExponentialBackoff(3,200,new RuntimeException("fallback",t)))).test();
        clock.advanceTimeBy(10,TimeUnit.SECONDS);
        if(!attempts.equals(List.of(0L,200L,600L,1400L,1400L,1600L,2000L,2800L)))throw new AssertionError(attempts);
        result.assertError(e -> e.getSuppressed().length==5 && e.getSuppressed()[0].getCause().getSuppressed().length==4);
    }
    static void allocations(boolean revised) {
        var mx=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        var source=Single.just(73);
        for(int batch=0;batch<6;batch++) {
            long before=mx.getCurrentThreadAllocatedBytes();
            for(int n=0;n<8000;n++) sink=policy(source,3,200,revised).blockingGet();
            long bytes=mx.getCurrentThreadAllocatedBytes()-before;
            if(!Integer.valueOf(73).equals(sink))throw new AssertionError();
            if(batch>=3)System.out.println((revised?"new":"old")+" successful Single allocated B/op: "+bytes/8000.0);
        }
    }
    public static void main(String[] args) {
        RxJavaPlugins.setComputationSchedulerHandler(unused -> clock);
        try {
            for(boolean revised : new boolean[]{false,true}) {
                for(int n : new int[]{0,1,3,5}) {
                    int d = n==5 ? 100 : 200;
                    for(int j=0;j<=n+1;j++) check(revised,n,d,j,-1);
                    for(int j=0;j<n;j++) check(revised,n,d,n+1,((1<<(j+1))-1)*d-1);
                }
                fallback(revised);
                System.out.println((revised?"new":"old")+": deadlines, cancellation, recovery, terminal causes and fallback passed");
            }
            int[] calls={0};
            var two=policy(Single.defer(()->Single.error(new IllegalStateException("call "+ ++calls[0]))),3,200,true);
            var a=two.test();var b=two.test();clock.advanceTimeBy(2,TimeUnit.SECONDS);
            a.assertError(e->e.getSuppressed().length==4 && e.getSuppressed()[0].getMessage().equals("call 1"));
            b.assertError(e->e.getSuppressed().length==4 && e.getSuppressed()[0].getMessage().equals("call 2"));
            var once=policy(Single.error(new IllegalStateException("no retry")),0,100,true);
            for(int i=0;i<2;i++) once.test().assertError(e->e.getSuppressed().length==1);
            System.out.println("overlapping subscriptions: independent cause histories");
        } finally { RxJavaPlugins.reset(); }
        allocations(false);allocations(true);
    }
}
