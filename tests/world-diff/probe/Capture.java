// SPDX-License-Identifier: LGPL-3.0-only
package worlddiff.hooks;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import worlddiff.Snapshot;

@Mixin(MinecraftServer.class)
abstract class Capture {
    @Unique private boolean worlddiff$started;

    @Inject(method = "tickChildren", at = @At("HEAD"))
    private void worlddiff$start(BooleanSupplier running, CallbackInfo ci) throws Exception {
        if (worlddiff$started || !Files.exists(Path.of("capture"))) return;
        worlddiff$started = true;
        var world = ((MinecraftServer) (Object) this).overworld();
        var args = Files.readString(Path.of("capture")).split(" ");
        var report = new Snapshot(world).capture(Integer.parseInt(args[0]), Integer.parseInt(args[1]),
                Integer.parseInt(args[2]), true, false);
        Files.writeString(Path.of("snapshot.tmp"), report);
        Files.move(Path.of("snapshot.tmp"), Path.of("snapshot"));
    }
}
