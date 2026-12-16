package gen.flowprobe.mixin;

import gen.flowprobe.FlowProbe;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MinecraftServer.class, remap = false)
abstract class FlowServerTarget {
    @Inject(method = "runServer()V", at = @At("HEAD"), allow = 1)
    private void flowprobe$installReport(CallbackInfo ci) {
        FlowProbe.installReport();
    }

    @Inject(method = "stopServer()V", at = @At("HEAD"), allow = 1)
    private void flowprobe$stopping(CallbackInfo ci) {
        FlowProbe.serverStopping();
    }

    @Inject(method = "stopServer()V", at = @At("RETURN"), allow = 1)
    private void flowprobe$stopped(CallbackInfo ci) {
        FlowProbe.serverStopped();
    }
}
