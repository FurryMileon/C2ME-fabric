package bench.hooks;

import bench.Activation;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.function.BooleanSupplier;

@Mixin(ServerLevel.class)
abstract class LevelProbe {
    @Inject(method="tick", at=@At("HEAD"))
    private void start(BooleanSupplier running, CallbackInfo ci) {
        var level=(ServerLevel)(Object)this;
        if(level.dimension()==Level.OVERWORLD) Activation.before(level);
    }
    @Inject(method="tick", at=@At("RETURN"))
    private void finish(BooleanSupplier running, CallbackInfo ci) throws Exception {
        var level=(ServerLevel)(Object)this;
        if(level.dimension()==Level.OVERWORLD) Activation.after(level);
    }
}
