package paired;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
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
abstract class Retarget {
    @Unique private CompletableFuture<CompoundTag> gate;
    @Unique private int stage;
    @Unique private int deadline;
    @Unique private Object original;

    @Inject(method="tick",at=@At("TAIL"))
    private void runTransition(BooleanSupplier running,CallbackInfo ci) throws Exception {
        var w=(ServerLevel)(Object)this;
        if(!"retarget".equals(System.getProperty("probe"))||w.dimension()!=Level.OVERWORLD||stage<0||w.getServer().getTickCount()<8)return;
        var p=new ChunkPos(-512,511);var cache=w.getChunkSource();var mgr=w.getEntityManager();
        var system=cache.chunkMap.getClass().getMethod("c2me$getTheChunkSystem").invoke(cache.chunkMap);
        int managed=(int)system.getClass().getMethod("vanillaIf$getManagedLevel",long.class).invoke(system,p.pack());
        if(stage!=0 && w.getServer().getTickCount()>deadline){gate.complete(null);throw new AssertionError("Stuck stage "+stage+" target "+managed);}
        try {
            switch(stage){
                case 0 -> {
                    var a=PersistentEntitySectionManager.class.getDeclaredField("permanentStorage");a.setAccessible(true);
                    var b=EntityStorage.class.getDeclaredField("simpleRegionStorage");b.setAccessible(true);
                    var io=(IOWorker)((SimpleRegionStorage)b.get(a.get(mgr))).chunkScanner();
                    gate=new CompletableFuture<>();io.store(p,gate::join).get(3,TimeUnit.SECONDS);
                    deadline=w.getServer().getTickCount()+160;
                    cache.addTicketWithRadius(TicketType.DRAGON,p,2);stage++;
                }
                case 1 -> {
                    var field=PersistentEntitySectionManager.class.getDeclaredField("chunkLoadStatuses");field.setAccessible(true);
                    if(!"PENDING".equals(String.valueOf(((Map<?,?>)field.get(mgr)).get(p.pack()))))return;
                    if(managed!=31)throw new AssertionError(managed);
                    original=system.getClass().getMethod("getHolder",Object.class).invoke(system,p);
                    cache.removeTicketWithRadius(TicketType.DRAGON,p,2);stage++;
                }
                case 2 -> {
                    if(managed<=33)return;
                    Files.writeString(Path.of("observed"),"31 -> "+managed);
                    cache.addTicketWithRadius(TicketType.DRAGON,p,1);stage++;
                }
                case 3 -> {
                    if(managed!=32)return;
                    if(system.getClass().getMethod("getHolder",Object.class).invoke(system,p)!=original)throw new AssertionError("holder was replaced");
                    if(mgr.areEntitiesLoaded(p.pack()))throw new AssertionError("read not held");
                    gate.complete(null);stage++;
                }
                case 4 -> {
                    if(mgr.isTicking(p))throw new AssertionError("promoted to 31");
                    if(!mgr.areEntitiesLoaded(p.pack())||!w.isPositionTickingWithEntitiesLoaded(p.pack()))return;
                    cache.removeTicketWithRadius(TicketType.DRAGON,p,1);stage++;
                }
                case 5 -> {
                    if(mgr.areEntitiesLoaded(p.pack())||cache.getChunkNow(p.x(),p.z())!=null)return;
                    Files.writeString(Path.of("result"),"same holder recovered at 32, block ticks enabled, entities stayed inactive, unloaded");
                    stage=-1;w.getServer().halt(false);
                }
            }
        } finally { if(stage==0&&gate!=null) gate.complete(null); }
    }
}
