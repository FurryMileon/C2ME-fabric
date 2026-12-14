import com.ishland.flowsched.scheduler.*;
import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.subjects.CompletableSubject;
import java.util.ArrayDeque;
import java.util.concurrent.*;

public class FlowProbe extends StatusAdvancingScheduler<Integer,Void,FlowProbe.Context,Void> {
    record Context(int id,FlowProbe scheduler) {}
    final ArrayDeque<Runnable> queue = new ArrayDeque<>();
    final CompletableSubject gate=CompletableSubject.create();
    final IllegalArgumentException rejection=new IllegalArgumentException("fixture");
    boolean locked;
    boolean failDown;
    int downgradeAttempts;
    static final RuntimeException earlyFailure = new IllegalArgumentException("synchronous");
    protected void onItemConstruct(ItemHolder<Integer,Void,Context,Void> h){
        if(h.getKey()==66)throw earlyFailure;
    }
    public Executor getBackgroundExecutor(){return queue::add;}
    public Stage getUnloadedStatus(){return Stage.OFF;}
    protected ExceptionHandlingAction handleTransactionException(ItemHolder<Integer,Void,Context,Void> h,ItemStatus<Integer,Void,Context> s,boolean up,Throwable e){return ExceptionHandlingAction.MARK_BROKEN;}
    protected Context makeContext(ItemHolder<Integer,Void,Context,Void> h,ItemStatus<Integer,Void,Context> s,KeyStatusPair<Integer,Void,Context>[] deps,boolean upgrade){return new Context(h.getKey(),this);}
    enum Stage implements ItemStatus<Integer,Void,Context>{
        OFF,BASE,READY;
        public Stage[] getAllStatuses(){return values();}
        public Completable upgradeToThis(Context c,Cancellable cancel){return this==READY&&c.id==2?c.scheduler.gate:Completable.complete();}
        public Completable postUpgradeToThis(Context c){return Completable.complete();}
        public Completable preDowngradeFromThis(Context c,Cancellable cancel){
            c.scheduler.downgradeAttempts++;
            return c.scheduler.failDown ? Completable.error(c.scheduler.rejection) : Completable.complete();
        }
        public Completable downgradeFromThis(Context c,Cancellable cancel){return Completable.complete();}
        @SuppressWarnings("unchecked") public KeyStatusPair<Integer,Void,Context>[] getDependencies(ItemHolder<Integer,Void,Context,?> h){
            if(this==BASE && h.getKey()==0)return new KeyStatusPair[]{new KeyStatusPair<>(9,BASE)};
            if(this==READY && h.getKey()==77)throw earlyFailure;
            if(this==READY && h.getKey()==88)return new KeyStatusPair[]{new KeyStatusPair<>(9,BASE),new KeyStatusPair<>(66,BASE)};
            return this==READY&&h.getKey()<2?new KeyStatusPair[]{new KeyStatusPair<>(h.getKey()+1,READY)}:EMPTY_DEPENDENCIES;
        }
    }
    void drain(){for(int n=0;!queue.isEmpty();n++){if(n>10000)throw new AssertionError("runaway");queue.remove().run();}}
    String describe(CompletableFuture<?> f){if(!f.isDone())return "pending";try{f.join();return "ready";}catch(CompletionException e){return e.getCause()==rejection?"error":e.getCause()==ItemHolder.UNLOADED_EXCEPTION?"unloaded":e.getCause().toString();}}
    void test(String variant){
        var end=addTicket(2,Stage.READY,null);drain();
        var leaf=end.getFutureForStatus(Stage.READY);
        if(variant.equals("late")){gate.onError(rejection);drain();}
        var start=addTicket(0,Stage.READY,null);
        var outer=start.getFutureForStatus(Stage.READY);
        outer.whenComplete((x,e)->locked=Thread.holdsLock(start));
        drain();
        if(variant.equals("cancel")){removeTicket(0,Stage.READY);drain();}
        if(variant.equals("success"))gate.onComplete();else if(!variant.equals("late"))gate.onError(rejection);
        drain();
        String state=describe(leaf)+"/"+describe(outer)+"/"+describe(end.getFutureForStatus(Stage.BASE));
        if(Boolean.getBoolean("strict")&&!variant.equals("cancel")&&getHolder(9)==null)throw new AssertionError("dropped lower-level dependency");
        if(!variant.equals("cancel"))removeTicket(0,Stage.READY);
        removeTicket(2,Stage.READY);drain();
        System.out.println(variant+":"+state+" remaining="+itemCount()+" held="+locked);
        String expected=switch(variant){case "cancel"->"error/unloaded/ready";case "success"->"ready/ready/ready";default->"error/error/ready";};
        if(Boolean.getBoolean("strict")&&(!expected.equals(state)||itemCount()!=0||locked&&!variant.equals("cancel")))throw new AssertionError(variant);
    }
    void failRegistration(int id) {
        var target=addTicket(id,Stage.READY,null);
        var f=target.getFutureForStatus(Stage.READY);
        drain();
        if(!f.isDone())throw new AssertionError("registration "+id);
        Throwable problem=f.handle((x,e)->e).join();
        while(problem!=null&&problem.getCause()!=null)problem=problem.getCause();
        if(problem!=earlyFailure)throw new AssertionError("lost failure "+id);
        removeTicket(id,Stage.READY);drain();
        if(itemCount()!=0)throw new AssertionError("leak "+id);
        System.out.println("registration "+id+":error remaining=0");
    }
    void failBeforeDowngrade(){
        var target=addTicket(7,Stage.READY,null);
        drain();failDown=true;removeTicket(7,Stage.READY);drain();
        if(downgradeAttempts!=1||target.getStatus()!=Stage.READY)throw new AssertionError("uncommitted downgrade");
        failDown=false;
        addTicket(7,Stage.READY,null);drain();removeTicket(7,Stage.READY);drain();
        if(itemCount()!=0)throw new AssertionError("leak");
        System.out.println("declined downgrade: recovered after new ticket remaining=0");
    }
    public static void main(String[] args){
        for(String variant:new String[]{"early","late","cancel","success"})new FlowProbe().test(variant);
        Cancellable c=new Cancellable();c.cancel();int[] x={0};c.setup(()->x[0]++);
        System.out.println("cancel-before-registration="+c.isCancelled()+" notifications="+x[0]);
        if(Boolean.getBoolean("strict")&&(!c.isCancelled()||x[0]!=1))throw new AssertionError();
        if(Boolean.getBoolean("strict")){
            new FlowProbe().failRegistration(77);
            new FlowProbe().failRegistration(88);
            new FlowProbe().failBeforeDowngrade();
        }
    }
}
