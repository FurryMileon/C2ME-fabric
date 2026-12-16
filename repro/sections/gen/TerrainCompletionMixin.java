package gen.sectioncheck;

import gen.sectionutil.SectionProof;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.chunk.status.WorldGenContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ChunkStatusTasks.class, remap = false)
abstract class TerrainCompletionMixin {
    @Inject(method = "buildTerrain", at = @At("RETURN"), cancellable = true, require = 1)
    private static void sectionProof$captureTerrain(
            WorldGenContext context, ChunkStep step, StaticCache2D<GenerationChunkHolder> cache,
            ChunkAccess chunk, CallbackInfoReturnable<CompletableFuture<ChunkAccess>> callback) {
        SectionProof proof = SectionProof.forTarget(context.level(), chunk.getPos());
        if (proof != null) {
            // 26.4 consumes the carving mask inside TERRAIN. Sample before FEATURES can mutate it.
            callback.setReturnValue(callback.getReturnValue().thenApply(proof::capture));
        }
    }
}
