package gen.hooks;

import gen.Generate;
import net.minecraft.world.level.Level;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.function.BooleanSupplier;

@Mixin(MinecraftServer.class)
abstract class GenHook {
    @Inject(method="tickChildren", at=@At("RETURN"))
    private void finish(BooleanSupplier running, CallbackInfo ci) throws Exception {
        var server=(MinecraftServer)(Object)this;
        var selected = switch (System.getenv().getOrDefault("GEN_DIMENSION", "overworld")) {
            case "nether" -> Level.NETHER;
            case "end" -> Level.END;
            default -> Level.OVERWORLD;
        };
        Generate.end(server.getLevel(selected));
    }
}
