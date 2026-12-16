package gen.waterhook;

import gen.waterprobe.WaterProof;
import java.security.NoSuchAlgorithmException;
import net.minecraft.server.dedicated.DedicatedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = DedicatedServer.class, remap = false)
abstract class WaterProbeHook {
    @Unique private static boolean waterprobe$ran;

    @Inject(method = "initServer()Z", at = @At("RETURN"))
    private void waterprobe$afterInit(CallbackInfoReturnable<Boolean> ci)
            throws ReflectiveOperationException, NoSuchAlgorithmException {
        if (waterprobe$ran || !ci.getReturnValueZ()) return;
        waterprobe$ran = true;
        WaterProof.run(((DedicatedServer) (Object) this).overworld());
    }
}
