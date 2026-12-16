import com.ishland.flowsched.scheduler.*;
import io.reactivex.rxjava3.core.Completable;
import java.util.ArrayDeque;
import java.util.concurrent.*;

public final class FutureCycles extends StatusAdvancingScheduler<Integer, Void, Integer, Void> {
    private final ArrayDeque<Runnable> queue=new ArrayDeque<>();
    private int callbacks;
    protected Executor getBackgroundExecutor(){return queue::add;}
    protected Level getUnloadedStatus(){return Level.OFF;}
    protected Integer makeContext(ItemHolder<Integer,Void,Integer,Void> holder, ItemStatus<Integer,Void,Integer> s,KeyStatusPair<Integer,Void,Integer>[] deps,boolean upgrade){return holder.getKey();}
    protected ExceptionHandlingAction handleTransactionException(ItemHolder<Integer,Void,Integer,Void> holder,ItemStatus<Integer,Void,Integer> status,boolean upgrade,Throwable problem){throw new AssertionError(problem);}
    enum Level implements ItemStatus<Integer,Void,Integer> {
        OFF, BASE, FULL, READY;
        private static final Level[] ALL=values();
        public Level[] getAllStatuses(){return ALL;}
        public Completable upgradeToThis(Integer c,Cancellable cancel){return Completable.complete();}
        public Completable postUpgradeToThis(Integer c){return Completable.complete();}
        public Completable preDowngradeFromThis(Integer c,Cancellable cancel){return Completable.complete();}
        public Completable downgradeFromThis(Integer c,Cancellable cancel){return Completable.complete();}
        @SuppressWarnings("unchecked") public KeyStatusPair<Integer,Void,Integer>[] getDependencies(ItemHolder<Integer,Void,Integer,?> holder){return EMPTY_DEPENDENCIES;}
    }
    private void drain(){for(int i=0;!queue.isEmpty();i++){if(i>4096)throw new AssertionError("stuck");queue.remove().run();}}
    private void reentrant() {
        var owner=addTicket(2,Level.BASE,null);
        drain();
        var trace=new java.util.ArrayList<String>();
        addTicket(2,Level.READY,()->trace.add("cancelled callback"));
        var first=owner.getFutureForStatus0(Level.FULL);
        var second=owner.getFutureForStatus0(Level.READY);
        var check=first.handle((value,failure)->{
            if(failure!=ItemHolder.UNLOADED_EXCEPTION)throw new AssertionError("lost cause");
            trace.add("first");
            addTicket(2,Level.READY,()->trace.add("new"));
            var next=owner.getFutureForStatus0(Level.READY);
            if(next==second || next.isDone() || second.isDone())throw new AssertionError("wrong generation");
            return next;
        });
        var old=second.handle((value,failure)->{
            if(failure!=ItemHolder.UNLOADED_EXCEPTION)throw new AssertionError("lost second cause");
            trace.add("second");
            return true;
        });
        removeTicket(2,Level.READY);
        drain();
        if(!check.isDone() || !old.isDone() || !old.join() || !trace.equals(java.util.List.of("first","second","new")))
            throw new AssertionError("callback order: "+trace);
        var next=check.join();
        if(!next.isDone() || next!=owner.getFutureForStatus0(Level.READY))throw new AssertionError("replacement lost");
        next.join();
        removeTicket(2,Level.READY);
        removeTicket(2,Level.BASE);
        drain();
        if(itemCount()!=0)throw new AssertionError("reentrant ticket leak");
        System.out.println("Reentrant waiter order and fresh future generation OK");
    }
    private void check(){
        var owner=addTicket(1,Level.BASE,null);drain();
        for(int round=0;round<1000;round++) {
            addTicket(1,Level.READY,()->callbacks++);
            var high=owner.getFutureForStatus(Level.READY);
            var middle=owner.getFutureForStatus(Level.FULL);
            if(high.isDone()||middle.isDone())throw new AssertionError("stale completed future");
            removeTicket(1,Level.READY);drain();
            for(var future:java.util.List.of(high,middle)){
                if(!future.isCompletedExceptionally())throw new AssertionError("listener stranded");
                try{future.join();throw new AssertionError();}catch(CompletionException e){if(e.getCause()!=ItemHolder.UNLOADED_EXCEPTION)throw e;}
            }
            if(!owner.getFutureForStatus(Level.BASE).isDone() || owner.getStatus()!=Level.BASE)throw new AssertionError("lost base");
            addTicket(1,Level.READY,()->callbacks++);drain();
            if(callbacks!=round+1||owner.getStatus()!=Level.READY||!owner.getFutureForStatus(Level.READY).isDone())throw new AssertionError("missed promotion");
            owner.getFutureForStatus(Level.READY).join();removeTicket(1,Level.READY);drain();
        }
        removeTicket(1,Level.BASE);drain();if(itemCount()!=0)throw new AssertionError("ticket leak");
        System.out.println("1000 cold cancellations, 2000 explicitly rejected waiters, "+callbacks+" completed reissues, no holders left");
    }
    public static void main(String[] args){new FutureCycles().check();new FutureCycles().reentrant();}
}
