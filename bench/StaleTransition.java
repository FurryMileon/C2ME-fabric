package latency.hooks;

import com.ishland.c2me.rewrites.chunksystem.common.NewChunkHolderVanillaInterface;
import com.ishland.c2me.rewrites.chunksystem.common.NewChunkStatus;
import com.ishland.c2me.rewrites.chunksystem.common.TheChunkSystem;
import com.ishland.c2me.rewrites.chunksystem.common.ducks.IChunkSystemAccess;
import com.ishland.flowsched.scheduler.ItemTicket;
import latency.Epoch;
import java.util.concurrent.CompletableFuture;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Pin the window after a request for 31 but before the scheduler can upgrade.
 * Replay the previous activation delivery on the main thread; the second, real
 * promotion must still activate the entity manager once all neighbours are ready. */
@Mixin(ServerLevel.class)
abstract class StaleTransition {
    @Unique private int stage;
    @Unique private boolean premature;

    @Inject(method="tick", at=@At("RETURN"))
    private void testDelayed31(BooleanSupplier running, CallbackInfo ci) throws Exception {
        ServerLevel world=(ServerLevel)(Object)this;
        if(world.dimension()!=Level.OVERWORLD || stage==5 || !Files.exists(Path.of("test-rings")))return;
        var pos=new ChunkPos(-512,511);
        var chunks=world.getChunkSource();
        var manager=world.getEntityManager();
        var system=((IChunkSystemAccess)chunks.chunkMap).c2me$getTheChunkSystem();
        switch(stage) {
            case 0 -> {
                // EntityStorage dispatches decode onto a main-thread queue.
                if(Epoch.loads.isEmpty())Epoch.failReadAhead(world);
                for(var read:Epoch.loads){
                    if(!read.isDone())return;
                    if(!read.join().isEmpty())throw new AssertionError("expected pristine entity region");
                }
                Epoch.level=world;
                chunks.addTicketWithRadius(TicketType.DRAGON,pos,2);
                stage++;
            }
            case 1 -> {
                if(!world.areEntitiesLoaded(pos.pack()) || !manager.isTicking(pos))return;
                Epoch.stale=system.getHolder(pos).getFutureForStatus0(NewChunkStatus.ENTITY_TICKING);
                chunks.addTicketWithRadius(TicketType.DRAGON,pos,1);
                chunks.removeTicketWithRadius(TicketType.DRAGON,pos,2);
                stage++;
            }
            case 2 -> {
                var holder=system.getHolder(pos);
                if(manager.isTicking(pos) || holder.isBusy() || holder.getStatus()!=NewChunkStatus.BLOCK_TICKING || holder.getTargetStatus()!=NewChunkStatus.BLOCK_TICKING)return;
                var view=holder.getUserData().get();
                var replay=TheChunkSystem.class.getDeclaredMethod("reconcileLevel",NewChunkHolderVanillaInterface.class,FullChunkStatus.class);
                replay.setAccessible(true);
                // Use a holder-level ticket: the scheduler has not yet been notified.
                var request=new ItemTicket(ItemTicket.TicketType.EXTERNAL,this,null);
                holder.addTicket(NewChunkStatus.ENTITY_TICKING,request);
                try {
                    if(holder.getStatus()!=NewChunkStatus.BLOCK_TICKING || holder.getTargetStatus()!=NewChunkStatus.ENTITY_TICKING)throw new AssertionError("window");
                    replay.invoke(system,view,FullChunkStatus.ENTITY_TICKING);
                    premature=manager.isTicking(pos);
                }finally{holder.removeTicket(NewChunkStatus.ENTITY_TICKING,request);}
                chunks.addTicketWithRadius(TicketType.DRAGON,pos,2);
                chunks.removeTicketWithRadius(TicketType.DRAGON,pos,1);
                stage++;
            }
            case 3 -> {
                if(!manager.isTicking(pos) || system.getHolder(pos).getStatus()!=NewChunkStatus.ENTITY_TICKING)return;
                chunks.removeTicketWithRadius(TicketType.DRAGON,pos,2);
                stage++;
            }
            case 4 -> {
                if(manager.isTicking(pos) || world.areEntitiesLoaded(pos.pack()))return;
                if(!Epoch.observed)throw new AssertionError("second generation not replayed");
                Files.writeString(Path.of("rings-ok"),"premature="+premature+", ready=true, unloaded=true");stage++;
            }
        }
    }
}

@Mixin(value=TheChunkSystem.class,remap=false)
abstract class ReplayReady {
    @Inject(method="publishLevel",at=@At("HEAD"),remap=false)
    private void replayOld(NewChunkHolderVanillaInterface view,FullChunkStatus status,
                           CompletableFuture<Void> generation, CallbackInfo ci) throws Exception {
        if(Epoch.stale==null || status!=FullChunkStatus.ENTITY_TICKING
                || !view.getPos().equals(new ChunkPos(-512,511)) || Epoch.observed || Epoch.stale==generation)return;
        Epoch.observed=true;
        var manager=Epoch.level.getEntityManager();
        if(manager.isTicking(view.getPos()) || generation.state()!=java.util.concurrent.Future.State.SUCCESS)
            throw new AssertionError("wrong transition window");
        var publish=TheChunkSystem.class.getDeclaredMethod("publishLevel",NewChunkHolderVanillaInterface.class,FullChunkStatus.class,CompletableFuture.class);
        publish.setAccessible(true);
        publish.invoke(this,view,status,Epoch.stale);
        if(manager.isTicking(view.getPos()))throw new AssertionError("old event published new generation");
    }
}
