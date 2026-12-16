package gen.climatecheck;

import gen.climateutil.ClimateProbe;
import java.security.NoSuchAlgorithmException;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ServerLevel.class, remap = false)
abstract class ClimateProbeHook {
    @Unique private static boolean climateprobe$ran;

    @Inject(method = "tick(Ljava/util/function/BooleanSupplier;)V", at = @At("RETURN"), require = 1)
    private void climateprobe$run(BooleanSupplier running, CallbackInfo ci)
            throws ReflectiveOperationException, NoSuchAlgorithmException {
        if (climateprobe$ran) return;
        climateprobe$ran = true;
        ClimateProbe.run(((ServerLevel) (Object) this).registryAccess());
    }
}
