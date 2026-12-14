package checks.hooks;
import checks.Proof;
import net.minecraft.world.level.chunk.storage.EntityStorage;
import net.minecraft.world.level.entity.ChunkEntities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityStorage.class)
abstract class SaveProbe {
    @Inject(method="storeEntities",at=@At("HEAD"))
    private void count(ChunkEntities<?> group, CallbackInfo ci) {
        if (!group.isEmpty() && group.getPos().x()==512 && group.getPos().z()==1) Proof.writes.incrementAndGet();
    }
}
