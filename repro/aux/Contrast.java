package paired;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.function.LongFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import net.minecraft.world.level.entity.Visibility;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
abstract class Contrast {
    @Unique private int probePhase;
    @Inject(method="tick",at=@At("TAIL"))
    private void exercise(BooleanSupplier running, CallbackInfo ci) throws Exception {
        var level=(ServerLevel)(Object)this;
        if(level.dimension()!=Level.OVERWORLD || probePhase<0) return;
        String mode=System.getProperty("probe");
        if(mode.equals("error")||mode.equals("retarget"))return;
        if(mode.equals("store")) {
            probePhase=-1;
            Files.writeString(Path.of("result"),exerciseStore());
            level.getServer().halt(false);
            return;
        }
        var mgr=level.getEntityManager();
        var p=new ChunkPos(27000,24000);
        if(mode.equals("publication")) {
            if(probePhase==0) {
                level.getChunk(p.x(),p.z());
                if(!mgr.areEntitiesLoaded(p.pack()))throw new AssertionError("FULL before entity read");
                mgr.saveAll();
                if(!mgr.areEntitiesLoaded(p.pack()))throw new AssertionError("save unloaded before publication");
                Files.writeString(Path.of("observed"),"loaded across save");
                probePhase=1;
            } else {
                Files.writeString(Path.of("result"),"synchronous FULL survived save");
                probePhase=-1;
                level.getServer().halt(false);
            }
            return;
        }
        if(probePhase==0) {
            if(mgr.areEntitiesLoaded(p.pack())) throw new AssertionError("target already loaded");
            mgr.updateChunkStatus(p,Visibility.TRACKED);
            probePhase=1;
        } else if(probePhase==1) {
            if(!mgr.areEntitiesLoaded(p.pack()))return;
            mgr.updateChunkStatus(p,Visibility.HIDDEN);
            if(mode.equals("save")) mgr.saveAll();
            if(mode.equals("autosave")) mgr.autoSave();
            if(mode.equals("retrack")) {
                mgr.updateChunkStatus(p,Visibility.HIDDEN);
                mgr.updateChunkStatus(p,Visibility.TICKING);
            }
            Files.writeString(Path.of("observed"),"beforeNextTickLoaded="+mgr.areEntitiesLoaded(p.pack()));
            probePhase=2;
        } else if (probePhase==2 && mode.equals("retrack")) {
            if(!mgr.areEntitiesLoaded(p.pack()) || !mgr.isTicking(p))throw new AssertionError("unloaded despite reactivation");
            mgr.updateChunkStatus(p,Visibility.HIDDEN);
            probePhase=3;
        } else {
            if(mgr.areEntitiesLoaded(p.pack()))throw new AssertionError("did not unload");
            Files.writeString(Path.of("result"),"unloaded after tick");
            probePhase=-1;
            level.getServer().halt(false);
        }
    }

    @Unique private static String outcome(CompletableFuture<?> f) throws Exception {
        try { f.get(2,TimeUnit.SECONDS); return "success"; }
        catch(TimeoutException e) { return "pending-2s"; }
        catch(ExecutionException e) {
            if (!"probe-failed-input".equals(e.getCause().getMessage()))throw e;
            return "supplier-exception";
        }
    }

    @Unique private static String exerciseStore() throws Exception {
        var c=Class.forName("com.ishland.c2me.rewrites.chunkio.common.C2MEStorageVanillaInterface");
        var ctor=c.getConstructor(RegionStorageInfo.class,Path.class,boolean.class,LongFunction.class);
        var info=new RegionStorageInfo("test",Level.OVERWORLD,"chunk");
        var p=new ChunkPos(-7,515);
        try(var io=(IOWorker)ctor.newInstance(info,Path.of("scratch-region"),false,null)) {
            var initial=new CompoundTag(); initial.putInt("n",1);
            io.store(p,initial).get(3,TimeUnit.SECONDS);
            io.synchronize(true).get(3,TimeUnit.SECONDS);
            var gate=new CompletableFuture<CompoundTag>();
            var receipt=io.store(p,gate::join);
            var waiting=io.loadAsync(p);
            io.loadAsync(new ChunkPos(0,0)).get(3,TimeUnit.SECONDS);
            if(waiting.isDone())throw new AssertionError("read escaped before supplier");
            boolean early=receipt.isDone();
            gate.completeExceptionally(new IllegalStateException("probe-failed-input"));
            String flush=outcome(io.synchronize(true));
            var read=io.loadAsync(p);
            String state=outcome(read);
            // A different key still progresses. Now replace the broken one with a valid tag.
            io.loadAsync(new ChunkPos(1,1)).get(3,TimeUnit.SECONDS);
            var replacement=new CompoundTag();replacement.putInt("n",2);
            io.store(p,replacement).get(3,TimeUnit.SECONDS);
            io.synchronize(true).get(3,TimeUnit.SECONDS);
            if(!replacement.equals(io.loadAsync(p).get(3,TimeUnit.SECONDS).orElseThrow())) throw new AssertionError("bad replacement");
            return "receiptBeforeRelease="+early+" receipt="+outcome(receipt)+" flush="+flush+" waiting="+outcome(waiting)+" read="+state+" readAfterOverwrite="+read.state()+" newRead=2";
        }
    }
}
