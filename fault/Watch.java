package audit.hooks;
import audit.Point;
import java.nio.file.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import com.ishland.flowsched.scheduler.ItemHolder;
import com.ishland.c2me.rewrites.chunksystem.common.NewChunkStatus;
import com.ishland.c2me.rewrites.chunksystem.common.ducks.IChunkSystemAccess;
import net.minecraft.server.level.*;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(ServerLevel.class)
abstract class Watch {
    @Unique int markTick=-1;
    @Unique CompletableFuture<?> exposed,raw;
    @Inject(method="tick",at=@At("TAIL"))
    private void observe(BooleanSupplier b, CallbackInfo ci) throws Exception {
        var level=(ServerLevel)(Object)this;
        if(level.dimension()!=Level.OVERWORLD || markTick==-2)return;
        if(Files.exists(Path.of("test-writes"))){
            markTick=-2;
            audit.Writes.verify();
            // Leave one real failed write on the overworld's storage. Shutdown
            // must report it and progress to the other worlds, not throw on join.
            var write=level.getChunkSource().chunkMap.write(Point.POS,()->{throw new IllegalStateException("shutdown-write-failure");});
            try{write.get(5,java.util.concurrent.TimeUnit.SECONDS);throw new AssertionError("failure not delivered");}
            catch(java.util.concurrent.ExecutionException e){
                if(!"shutdown-write-failure".equals(e.getCause().getMessage()))throw e;
            }
            level.getServer().halt(false);
            return;
        }
        var chunks=level.getChunkSource();
        if(markTick<0){
            chunks.addTicketWithRadius(TicketType.DRAGON,Point.POS,2);
            markTick=0;
            return;
        }
        if(!Point.injected.get())return;
        var system=((IChunkSystemAccess)chunks.chunkMap).c2me$getTheChunkSystem();
        var holder=system.getHolder(Point.POS);
        if(exposed==null){
            exposed=holder.getUserData().get().getFullChunkFuture();
            raw=holder.getFutureForStatus0(NewChunkStatus.SERVER_ACCESSIBLE);
            if(raw.isDone() || exposed.isDone())throw new AssertionError("probe too late");
            Point.stage.completeExceptionally(new IllegalStateException("intentional-structure-failure"));
        }
        boolean broken=(holder.getFlags() & ItemHolder.FLAG_BROKEN)!=0;
        if(broken){
            if(markTick==0 || markTick==40){
                var fresh=holder.getUserData().get().getFullChunkFuture();
                Files.writeString(Path.of("observation"),"broken=true t+"+markTick+" raw="+raw.state()+" public="+exposed.state()+" fresh="+fresh.state()+" busy="+holder.isBusy()+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
                if(markTick==40){markTick=-2;return;}
            }
            markTick++;
        }
    }
}
