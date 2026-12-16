package gen.supportproof;

import gen.supportprobe.BeardifierProof;
import java.security.NoSuchAlgorithmException;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MinecraftServer.class, remap = false)
public abstract class SupportProbe {
    @Inject(method = "runServer()V", at = @At("HEAD"))
    private void supportProbe$run(CallbackInfo ci) throws NoSuchAlgorithmException {
        BeardifierProof.run();
    }
}
