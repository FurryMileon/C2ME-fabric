package gen.hooks;

import gen.LeaseObservations;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="net.minecraft.world.level.levelgen.material.MaterialRuleContext$PrefillableDensityGetter")
abstract class Borrow {
    @Shadow private DensityBuffer prefillBuffer;
    @Inject(method="prefillIfNeeded",at=@At(value="FIELD",opcode=181,shift=At.Shift.AFTER,
            target="Lnet/minecraft/world/level/levelgen/material/MaterialRuleContext$PrefillableDensityGetter;prefillBuffer:Lnet/minecraft/world/level/levelgen/densityfunction/DensityBuffer;"))
    private void lent(CallbackInfo ci){ LeaseObservations.acquire(prefillBuffer); }
}
@Mixin(ScopedDensityBuffer.class)
abstract class ReturnBuffer {
    @Inject(method="close",at=@At("HEAD"))
    private void returned(CallbackInfo ci){ LeaseObservations.close((DensityBuffer)(Object)this); }
}
