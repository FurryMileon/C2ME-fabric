package gen.pairprobe.mixin;

import gen.pairprobe.PairProof;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.ExecutionException;
import java.util.function.BooleanSupplier;

@Mixin(value = MinecraftServer.class, remap = false)
abstract class PairProbeHook {
    @Unique private static final boolean pairprobe$requested = "1".equals(System.getenv("PAIR_PROBE"));
    @Unique private static boolean pairprobe$ran;

    @Inject(method = "tickChildren(Ljava/util/function/BooleanSupplier;)V", at = @At("RETURN"), require = 1)
    private void pairprobe$run(BooleanSupplier time, CallbackInfo ci) {
        if (!pairprobe$requested || pairprobe$ran) return;
        pairprobe$ran = true;
        try {
            PairProof.run();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError("PAIR_PROBE FAIL: interrupted", interrupted);
        } catch (ReflectiveOperationException | ExecutionException failed) {
            throw new AssertionError("PAIR_PROBE FAIL: dependency probe threw", failed);
        }
    }
}
