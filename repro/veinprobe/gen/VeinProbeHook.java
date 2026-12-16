package gen.veincheck;

import gen.veinutil.VeinProbe;
import java.security.NoSuchAlgorithmException;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ServerLevel.class, remap = false)
abstract class VeinProbeHook {
    @Unique private boolean veinprobe$ran;

    @Inject(method = "tick(Ljava/util/function/BooleanSupplier;)V", at = @At("RETURN"))
    private void veinprobe$run(BooleanSupplier running, CallbackInfo ci)
            throws ReflectiveOperationException, NoSuchAlgorithmException {
        if (veinprobe$ran || !VeinProbe.REQUESTED) return;
        var level = (ServerLevel) (Object) this;
        if (level.dimension() != Level.OVERWORLD) return;
        veinprobe$ran = true;
        VeinProbe.run(level);
    }
}
