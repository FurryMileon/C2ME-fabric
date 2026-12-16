package gen.sculkcheck;

import gen.sculkutil.SculkProbe;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MinecraftServer.class, remap = false)
abstract class SculkProbeHook {
    @Unique private static final boolean sculkprobe$requested = "1".equals(System.getenv("SCULK_PROBE"));
    @Unique private static boolean sculkprobe$ran;

    @Inject(method = "tickChildren(Ljava/util/function/BooleanSupplier;)V", at = @At("RETURN"))
    private void sculkprobe$run(BooleanSupplier running, CallbackInfo ci) throws ReflectiveOperationException {
        if (!sculkprobe$requested || sculkprobe$ran) return;
        var level = ((MinecraftServer) (Object) this).overworld();
        sculkprobe$ran = true;
        SculkProbe.run(level);
    }
}
