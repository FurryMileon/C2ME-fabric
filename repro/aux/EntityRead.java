package paired;

import java.nio.file.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.storage.*;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
abstract class EntityRead {
    @Unique private int phase;
    @Unique private IOWorker worker;
    @Unique private CompletableFuture<?> request;
    @Unique private int maxTick;
    @Inject(method="tick",at=@At("TAIL"))
    private void failStorage(BooleanSupplier running, CallbackInfo ci) throws Exception {
        var w=(ServerLevel)(Object)this;
        if(!"error".equals(System.getProperty("probe"))||w.dimension()!=Level.OVERWORLD || phase<0 || w.getServer().getTickCount()<8)return;
        var p=new ChunkPos(128,123);var cache=w.getChunkSource();var mgr=w.getEntityManager();
        if(phase!=0 && w.getServer().getTickCount()>maxTick) throw new AssertionError("Stuck at "+phase);
        switch(phase){
            case 0 -> {
                var a=PersistentEntitySectionManager.class.getDeclaredField("permanentStorage");a.setAccessible(true);
                var b=EntityStorage.class.getDeclaredField("simpleRegionStorage");b.setAccessible(true);
                worker=(IOWorker)((SimpleRegionStorage)b.get(a.get(mgr))).chunkScanner();
                if(!worker.getClass().getName().contains("C2ME"))throw new AssertionError(worker);
                worker.store(p,()->{ throw new IllegalStateException("intentional-entity-source"); }).get(3,TimeUnit.SECONDS);
                worker.synchronize(true).get(3,TimeUnit.SECONDS);
                request=cache.addTicketAndLoadWithRadius(TicketType.DRAGON,p,0);
                maxTick=w.getServer().getTickCount()+200;
                phase++;
            }
            case 1 -> {
                if(!request.isDone() || cache.getChunkNow(p.x(),p.z())==null)return;
                request.join();
                if(w.areEntitiesLoaded(p.pack()))throw new AssertionError("fabricated a successful read");
                Files.writeString(Path.of("observed"),"terrain completed; entities not loaded");
                cache.removeTicketWithRadius(TicketType.DRAGON,p,0);
                phase++;
            }
            case 2 -> {
                if(cache.getChunkNow(p.x(),p.z())!=null)return;
                try {worker.loadAsync(p).get(3,TimeUnit.SECONDS);throw new AssertionError("old data silently overwritten");}
                catch(ExecutionException expected){if(!"intentional-entity-source".equals(expected.getCause().getMessage()))throw expected;}
                worker.store(p,(CompoundTag)null).get(3,TimeUnit.SECONDS);
                worker.synchronize(true).get(3,TimeUnit.SECONDS);
                cache.addTicketWithRadius(TicketType.DRAGON,p,2);
                phase++;
            }
            case 3 -> {
                if(!mgr.isTicking(p)||!mgr.areEntitiesLoaded(p.pack()))return;
                cache.removeTicketWithRadius(TicketType.DRAGON,p,2);
                phase++;
            }
            case 4 -> {
                if(mgr.areEntitiesLoaded(p.pack())||cache.getChunkNow(p.x(),p.z())!=null)return;
                Files.writeString(Path.of("result"),"failure observed, old data protected, reactivation and second unload completed");
                phase=-1;w.getServer().halt(false);
            }
        }
    }
}
