package gen.runhook;

import gen.runprobe.RunProof;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import net.minecraft.world.level.levelgen.feature.SimpleBlockFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = {SimpleBlockFeature.class, OreFeature.class}, remap = false)
abstract class RunTerminalHook {
    @Inject(method = "place(Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/chunk/ChunkGenerator;Lnet/minecraft/util/RandomSource;Lnet/minecraft/core/BlockPos;)Z",
            at = @At("HEAD"), cancellable = true)
    private void runprobe$record(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos,
                                 CallbackInfoReturnable<Boolean> ci) {
        Boolean result = RunProof.recordRegistryTerminal((Feature) (Object) this, level, generator, random, pos);
        if (result != null) ci.setReturnValue(result);
    }
}
