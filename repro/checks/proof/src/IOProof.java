package checks;

import com.ishland.c2me.rewrites.chunkio.common.C2MEStorageThread;
import com.ishland.c2me.base.common.scheduler.*;
import com.ishland.flowsched.executor.LockToken;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import net.minecraft.world.level.Level;
import net.minecraft.nbt.CompoundTag;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

class IOProof {
    static String status(CompletableFuture<?> f) throws Exception {
        try { f.get(3,TimeUnit.SECONDS); return "ok"; }
        catch (CancellationException t) {return "cancelled";}
        catch (TimeoutException t) {return "timeout";}
        catch (ExecutionException t) {return t.getCause().getMessage();}
    }
    static void run() throws Exception {
        StringBuilder out=new StringBuilder();
        var m=new SchedulingManager(Runnable::run);
        var failure=new IllegalStateException("audit-rejected");
        var post=new CountDownLatch(1);
        var t=new ScheduledTask<Integer>(129L,()->{throw failure;},new LockToken[0]);
        t.addPostExec(post::countDown);
        m.enqueue(t);
        out.append("caller=").append(status(t.getFuture())).append("\ncleanup=").append(post.await(2,TimeUnit.SECONDS));
        var field=m.getClass().getDeclaredField("pos2Tasks"); field.setAccessible(true);
        var actions=new AtomicInteger();
        var early=new CountDownLatch(1);
        var race=new ScheduledTask<Integer>(199L,()->{actions.incrementAndGet();early.countDown();return CompletableFuture.completedFuture(42);},new LockToken[0]){
            @Override public void addPostExec(Runnable action){
                m.updatePriorityFromLevelOnMain(199L,1);
                try{out.append("\nranBeforeRegistration=").append(early.await(1,TimeUnit.SECONDS));}catch(InterruptedException e){throw new AssertionError(e);}
                super.addPostExec(action);
            }
        };
        m.enqueue(race);
        out.append("\nraceResult=").append(race.getFuture().get(2,TimeUnit.SECONDS));
        var marker=new CountDownLatch(1);
        m.enqueue(412L,marker::countDown);
        if(!marker.await(2,TimeUnit.SECONDS))throw new AssertionError();
        out.append("\nactions=").append(actions.get());
        var registry=(Map<?,?>)field.get(m);
        out.append("\nfailedRetained=").append(registry.containsKey(129L)).append("\npublishedRetained=").append(registry.containsKey(199L));
        var releaseFailure=new ScheduledTask<Integer>(87L,()->CompletableFuture.completedFuture(42), new LockToken[0]);
        AtomicInteger cleaned=new AtomicInteger();
        releaseFailure.addPostExec(cleaned::incrementAndGet);
        releaseFailure.run(()->{throw failure;});
        out.append("\nreleaseFailure=").append(status(releaseFailure.getFuture())).append("/").append(cleaned.get());
        var path=Files.createDirectory(Path.of("io"));
        var info=new RegionStorageInfo("c2-proof",Level.OVERWORLD,"chunk");
        var io=new C2MEStorageThread(info,path,false,null);
        var source=new CompletableFuture<CompoundTag>();
        var ack=io.setChunkData(1L,source);
        var pendingRead=io.getChunkData(1L,null);
        io.getChunkData(7L,null).get(5,TimeUnit.SECONDS);
        out.append("\nprematureAck=").append(ack.isDone());
        var failedFlush=io.flush(true);
        io.getChunkData(17L,null).get(5,TimeUnit.SECONDS);
        source.completeExceptionally(failure);
        out.append("\nfailedWrite=").append(status(ack));
        out.append("\nfailedFlush=").append(status(failedFlush));
        out.append("\nfailedRead=").append(status(pendingRead));
        out.append("\nretryRead=").append(status(io.getChunkData(1L,null)));
        var first=new CompletableFuture<CompoundTag>();
        var waiting=io.setChunkData(1L,first);
        var data=new CompoundTag(); data.putInt("n",23);
        var latest=io.setChunkData(1L,data);
        var flush=io.flush(false);
        out.append("\nunresolvedSuperseded=").append(status(flush));
        first.complete(new CompoundTag());
        out.append("\nold=").append(status(waiting)).append("\nnew=").append(status(latest));
        var readSource=new CompletableFuture<CompoundTag>();
        var writeCopy=io.setChunkData(2L,readSource);
        var copy=io.getChunkData(2L,null);
        io.getChunkData(9L,null).get(5,TimeUnit.SECONDS);
        readSource.complete(data);
        out.append("\nalias=").append(copy.get(5,TimeUnit.SECONDS)==data);
        writeCopy.get(5,TimeUnit.SECONDS);
        io.close().get(5,TimeUnit.SECONDS);
        out.append("\nclosedWrite=").append(status(io.setChunkData(1L,data)));
        var reopened=new C2MEStorageThread(info,path,false,null);
        out.append("\nvalue=").append(reopened.getChunkData(1L,null).get(5,TimeUnit.SECONDS).getIntOr("n",-1));
        reopened.setChunkData(1L,(CompoundTag)null).get(5,TimeUnit.SECONDS);
        reopened.close().get(5,TimeUnit.SECONDS);
        var again=new C2MEStorageThread(info,path,false,null);
        out.append("\ndeleted=").append(again.getChunkData(1L,null).get(5,TimeUnit.SECONDS)==null);
        var deferred=new CompletableFuture<CompoundTag>();
        var discard=again.setChunkData(2L,deferred);
        discard.cancel(false);
        var finalWrite=again.setChunkData(2L,data);
        var close1=again.close();
        var close2=again.close();
        out.append("\ncoalesced=").append(status(finalWrite)).append("/").append(status(close1)).append("/").append(status(close2));
        deferred.completeExceptionally(failure);
        var check=new C2MEStorageThread(info,path,false,null);
        out.append("\nlastValue=").append(check.getChunkData(2L,null).get(5,TimeUnit.SECONDS).getIntOr("n",-1));
        check.close().get(5,TimeUnit.SECONDS);
        Files.writeString(Path.of("io-data"),out.toString());
    }
}
