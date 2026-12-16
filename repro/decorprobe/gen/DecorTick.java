package gen.decorprobe.mixin;

import gen.decorprobe.DecorProbe;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MinecraftServer.class, remap = false)
abstract class DecorTick {
    @Inject(method = "stopServer", at = @At("HEAD"))
    private void decorprobe$coverage(CallbackInfo ci) throws ReflectiveOperationException {
        if (!"1".equals(System.getenv("DECOR_PATHS"))) return;
        Class.forName("coverage.Events").getMethod("finish").invoke(null);
        for (String id : new String[]{"lichen.LichenSearch", "snow.SnowScan", "sculk.WorldgenHooks", "spread.VeinOcclusion"}) {
            Class<?> type = Class.forName("com.ishland.c2me.opts.worldgen.kernels." + id);
            for (var field : type.getDeclaredFields()) {
                if (field.getType() == boolean.class || field.getName().equals("FIELDS")) {
                    field.setAccessible(true);
                    System.out.println("PATH_GUARD " + id + "." + field.getName() + "=" + field.get(null));
                }
            }
        }
    }

    @Inject(method = "tickChildren(Ljava/util/function/BooleanSupplier;)V", at = @At("RETURN"))
    private void decorprobe$finishOrdered(BooleanSupplier time, CallbackInfo ci) {
        DecorProbe.finishOrdered();
    }
}
