package gen.runhook;

import gen.runprobe.RunProof;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ChunkGenerator.class, remap = false)
abstract class RunDecorationHook {
    @Unique private static final AtomicBoolean runprobe$ran = new AtomicBoolean();

    @Inject(method = "applyBiomeDecoration(Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/StructureManager;)V",
            at = @At("HEAD"))
    private void runprobe$verify(WorldGenLevel level, ChunkAccess chunk, StructureManager structures, CallbackInfo ci) {
        var center = chunk.getPos();
        if (center.x() != 0 || center.z() != 0 || !(level instanceof WorldGenRegion region)
                || region.getLevel().dimension() != Level.OVERWORLD || !runprobe$ran.compareAndSet(false, true)) return;
        RunProof.run(region, (ChunkGenerator) (Object) this);
    }
}
