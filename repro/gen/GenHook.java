package gen.hooks;

import gen.Generate;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.function.BooleanSupplier;

@Mixin(ServerLevel.class)
abstract class GenHook {
    @Inject(method="tick", at=@At("RETURN"))
    private void finish(BooleanSupplier running, CallbackInfo ci) throws Exception {
        var level=(ServerLevel)(Object)this;
        if(level.dimension()==Level.OVERWORLD) Generate.end(level);
    }
}
