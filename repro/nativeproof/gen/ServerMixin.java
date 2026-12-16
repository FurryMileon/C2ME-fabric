package gen.nativetest;

import gen.nativeutil.NativeProof;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MinecraftServer.class, remap = false)
abstract class ServerMixin {
    @Inject(method = "runServer()V", at = @At("HEAD"), require = 1)
    private void nativeproof$begin(CallbackInfo ci) {
        NativeProof.begin(this);
    }

    @Inject(method = "tickServer(Ljava/util/function/BooleanSupplier;)V", at = @At("RETURN"), require = 1)
    private void nativeproof$afterTick(CallbackInfo ci) {
        NativeProof.afterTick(this);
    }

    @Inject(method = "stopServer()V", at = @At("RETURN"), require = 1)
    private void nativeproof$stop(CallbackInfo ci) {
        NativeProof.stopped(this);
    }
}
