package gen.active;
import gen.cover.Coverage;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=MinecraftServer.class,remap=false)
abstract class Report {
    @Inject(method="tickServer(Ljava/util/function/BooleanSupplier;)V",at=@At("RETURN"))
    private void counts(CallbackInfo ci) { Coverage.tick(); }
}
