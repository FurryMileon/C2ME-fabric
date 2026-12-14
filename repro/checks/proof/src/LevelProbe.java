package checks.hooks;

import checks.Proof;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.function.BooleanSupplier;

@Mixin(ServerLevel.class)
abstract class LevelProbe {
    @Inject(method="tick", at=@At("RETURN"))
    private void observe(BooleanSupplier running, CallbackInfo ci) throws Exception {
        var level=(ServerLevel)(Object)this;
        if(level.dimension()==Level.OVERWORLD) Proof.tick(level);
    }
}
