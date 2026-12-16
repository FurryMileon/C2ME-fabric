package gen.hooks;

import gen.Generate;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkStatusTasks.class)
abstract class TerrainHook {
    @Inject(method="lambda$buildTerrain$0", at=@At("HEAD"))
    private static void inspect(ChunkAccess input, ChunkAccess generated, CallbackInfoReturnable<ChunkAccess> cir) throws Exception {
        Generate.capture(generated);
    }
}
