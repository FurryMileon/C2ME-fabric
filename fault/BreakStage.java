package audit.hooks;
import audit.Point;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(ChunkStatusTasks.class)
abstract class BreakStage {
    @Inject(method="generateStructureStarts",at=@At("HEAD"),cancellable=true)
    private static void hold(WorldGenContext c, ChunkStep step, StaticCache2D<GenerationChunkHolder> cache, ChunkAccess chunk,
                             CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir){
        if (chunk.getPos().equals(Point.POS) && Point.injected.compareAndSet(false,true)) cir.setReturnValue(Point.stage);
    }
}
