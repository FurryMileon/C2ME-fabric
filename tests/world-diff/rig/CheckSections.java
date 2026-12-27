// SPDX-License-Identifier: LGPL-3.0-only
package worlddiff.hooks;

import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import worlddiff.LithiumSections;

import java.util.function.BooleanSupplier;

@Mixin(MinecraftServer.class)
abstract class CheckSections {
    @Unique private LithiumSections worlddiff$probe;

    @Inject(method = "tickChildren", at = @At("HEAD"))
    private void worlddiff$check(BooleanSupplier running, CallbackInfo ci) throws Exception {
        if (worlddiff$probe == null) worlddiff$probe = new LithiumSections();
        worlddiff$probe.step(((MinecraftServer) (Object) this).overworld());
    }
}
