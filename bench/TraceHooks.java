package latency.hooks;

import latency.Visibility;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerChunkCache.class)
abstract class OnDistance {
    @Inject(method="runDistanceManagerUpdates",at=@At("RETURN"))
    private void tickets(CallbackInfoReturnable<Boolean> ci) {
        Visibility.afterTickets((ServerChunkCache)(Object)this);
    }
}
@Mixin(ServerLevel.class)
abstract class OnTick {
    @Inject(method="tick",at=@At("RETURN"))
    private void end(BooleanSupplier running,CallbackInfo ci) throws Exception {
        Visibility.afterTick((ServerLevel)(Object)this);
    }
}
