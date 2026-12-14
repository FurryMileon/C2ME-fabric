package audit;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.LongFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.*;

public class Writes {
    private static final RuntimeException failure=new IllegalStateException("deliberate-supplier-error");
    static void expectFailure(CompletableFuture<?> f) throws Exception {
        try { f.get(5,TimeUnit.SECONDS);throw new AssertionError("lost supplier failure"); }
        catch(ExecutionException e){ if(e.getCause()!=failure) throw e; }
    }
    public static void verify() throws Exception {
        var dir=Path.of("aux-storage");
        var pos=new ChunkPos(-7,515);
        var info=new RegionStorageInfo("oracle",Level.OVERWORLD,"chunk");
        var c=Class.forName("com.ishland.c2me.rewrites.chunkio.common.C2MEStorageVanillaInterface");
        var ctor=c.getConstructor(RegionStorageInfo.class,Path.class,boolean.class,LongFunction.class);
        var data=new CompoundTag();data.putInt("item",191);
        var next=new CompoundTag();next.putInt("item",207);
        try(var io=(IOWorker)ctor.newInstance(info,dir,false,null)) {
            io.store(pos,data).get(5,TimeUnit.SECONDS);
            io.synchronize(true).get(5,TimeUnit.SECONDS);
            var block=new CompletableFuture<CompoundTag>();
            var write=io.store(pos,block::join);
            var pending=io.loadAsync(pos);
            var flush=io.synchronize(true);
            io.loadAsync(new ChunkPos(12,13)).get(5,TimeUnit.SECONDS);
            if(pending.isDone()||write.isDone()||flush.isDone())throw new AssertionError("premature success");
            block.completeExceptionally(failure);
            expectFailure(write);expectFailure(pending);expectFailure(flush);expectFailure(io.loadAsync(pos));
            var late=new CompletableFuture<CompoundTag>();
            var cancelled=io.store(pos,late::join);
            if(!cancelled.cancel(false))throw new AssertionError("cancel");
            late.complete(next);
            io.synchronize(true).get(5,TimeUnit.SECONDS);
            if(!next.equals(io.loadAsync(pos).get(5,TimeUnit.SECONDS).orElseThrow()))throw new AssertionError("cancelled the write");
            var pendingWrites=new ArrayList<CompletableFuture<Void>>();
            for(int i=0;i<240;i++) {
                int val=i;
                pendingWrites.add(io.store(new ChunkPos(77+i%11,-2),()->{var tag=new CompoundTag();tag.putInt("n",val);return tag;}));
            }
            io.synchronize(true).get(10,TimeUnit.SECONDS);
            CompletableFuture.allOf(pendingWrites.toArray(CompletableFuture[]::new)).get(10,TimeUnit.SECONDS);
        }
        try(var io=(IOWorker)ctor.newInstance(info,dir,false,null)) {
            if(!next.equals(io.loadAsync(pos).get(5,TimeUnit.SECONDS).orElseThrow()))throw new AssertionError("reopen");
            for(int i=229;i<240;i++) {
                var value=io.loadAsync(new ChunkPos(77+i%11,-2)).get(5,TimeUnit.SECONDS).orElseThrow();
                if(value.getIntOr("n",-1)!=i)throw new AssertionError("stored "+value+" not "+i);
            }
        }
        Files.writeString(Path.of("observation"),"read, receipt and flush saw intentional failure; durable recovery after overwrite, cancellation, 240 overlapping writes and reopen OK\n");
    }
}
