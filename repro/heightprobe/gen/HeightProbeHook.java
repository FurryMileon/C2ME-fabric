package gen.heightprobe.mixin;

import gen.sculkutil.HeightProbe;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MinecraftServer.class, remap = false)
abstract class HeightProbeHook {
    @Unique private static final boolean heightprobe$requested = "1".equals(System.getenv("HEIGHT_PROBE"));
    @Unique private static boolean heightprobe$ran;

    @Inject(method = "tickChildren(Ljava/util/function/BooleanSupplier;)V", at = @At("RETURN"), require = 1)
    private void heightprobe$run(BooleanSupplier time, CallbackInfo ci) throws ReflectiveOperationException {
        if (!heightprobe$requested || heightprobe$ran) return;
        heightprobe$ran = true;
        HeightProbe.run(((MinecraftServer) (Object) this).overworld());
    }
}
