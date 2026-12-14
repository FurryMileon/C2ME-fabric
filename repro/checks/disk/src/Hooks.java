package replay.hooks;

import com.ishland.c2me.rewrites.chunksystem.common.ChunkLoadingContext;
import com.ishland.c2me.rewrites.chunksystem.common.statuses.ReadFromDisk;
import com.ishland.flowsched.scheduler.Cancellable;
import io.reactivex.rxjava3.core.Completable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import replay.Disk;
import java.util.concurrent.CompletionStage;

@Mixin(ServerLevel.class)
abstract class Tick {
    @Inject(method="tick",at=@At("RETURN"))
    private void step(CallbackInfo ci) throws Exception {
        var level=(ServerLevel)(Object)this;
        if(level.dimension()==Level.OVERWORLD) Disk.tick(level);
    }
}
@Mixin(value=ReadFromDisk.class,remap=false)
abstract class HoldLighting {
    @Inject(method="syncWithLightEngine",at=@At("RETURN"),cancellable=true,remap=false)
    private void pause(ChunkLoadingContext ctx,CallbackInfoReturnable<CompletionStage<?>> ci){
        ci.setReturnValue(Disk.gate(ctx,ci.getReturnValue()));
    }
    @Inject(method="downgradeFromThis(Lcom/ishland/c2me/rewrites/chunksystem/common/ChunkLoadingContext;Lcom/ishland/flowsched/scheduler/Cancellable;)Lio/reactivex/rxjava3/core/Completable;",at=@At("HEAD"),remap=false)
    private void count(ChunkLoadingContext ctx,Cancellable cancellable,CallbackInfoReturnable<Completable> ci){Disk.beforeDrop(ctx);}
}
