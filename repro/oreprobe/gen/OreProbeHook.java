package gen.orehook;

import gen.oreprobe.OreProbe;
import net.minecraft.server.dedicated.DedicatedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = DedicatedServer.class, remap = false)
abstract class OreProbeHook {
    @Unique private boolean oreprobe$ran;

    @Inject(method = "initServer()Z", at = @At("RETURN"))
    private void oreprobe$afterInit(CallbackInfoReturnable<Boolean> ci) {
        if (oreprobe$ran || !ci.getReturnValueZ()) return;
        oreprobe$ran = true;
        OreProbe.run(((DedicatedServer) (Object) this).overworld());
    }
}
