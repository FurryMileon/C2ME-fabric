// SPDX-License-Identifier: LGPL-3.0-only
package gen.rimprobe.mixin;

import gen.rimprobe.RimProbe;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MinecraftServer.class, remap = false)
abstract class RimProbeHook {
    @Unique private boolean rimprobe$started;

    @Inject(method = "tickChildren(Ljava/util/function/BooleanSupplier;)V", at = @At("RETURN"), require = 1)
    private void rimprobe$afterTick(BooleanSupplier running, CallbackInfo ci) throws Exception {
        if (rimprobe$started || !RimProbe.enabled()) return;
        rimprobe$started = true;
        RimProbe.run(((MinecraftServer) (Object) this).registryAccess());
    }
}
