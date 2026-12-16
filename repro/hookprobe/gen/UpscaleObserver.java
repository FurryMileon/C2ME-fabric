package gen.compat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.atomic.AtomicBoolean;

@Mixin(targets = "net.minecraft.world.level.levelgen.densityfunction.op.upscale.UpscaleFunction$Sampler", remap = false)
public abstract class UpscaleObserver {
    @Unique private static final AtomicBoolean test$observed = new AtomicBoolean();

    @Inject(method = "sampleVolume", at = @At("HEAD"), require = 1)
    private void test$observe(CallbackInfo ci) {
        if (test$observed.compareAndSet(false, true)) System.out.println("FOREIGN_OBSERVER UpscaleObserver");
    }
}
