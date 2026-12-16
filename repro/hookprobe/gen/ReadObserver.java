package gen.compat;

import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.concurrent.atomic.AtomicBoolean;

@Mixin(WorldGenRegion.class)
abstract class ReadObserver {
    @Shadow @Final private int centerChunkX;
    @Shadow @Final private int centerChunkZ;
    @Unique private static final AtomicBoolean test$center = new AtomicBoolean();
    @Unique private static final AtomicBoolean test$neighbor = new AtomicBoolean();
    @Unique private static final AtomicBoolean test$particle = new AtomicBoolean();
    @Unique private static final AtomicBoolean test$read = new AtomicBoolean();

    @Inject(method="levelEvent",at=@At("HEAD"))
    private void onEvent(Entity player, int type, BlockPos pos, int data, CallbackInfo ci) {
        if (type == 3006 && test$particle.compareAndSet(false,true)) {
            System.out.println("FOREIGN_OBSERVER particle="+type);
        }
    }

    @Inject(method="getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",at=@At("HEAD"))
    private void onDependency(int x, int z, ChunkStatus status, boolean required, CallbackInfoReturnable<ChunkAccess> cir) {
        if (status == ChunkStatus.EMPTY && required && !test$read.get()
                && StackWalker.getInstance().walk(trace -> trace.anyMatch(frame -> frame.getMethodName().equals("getBlockState")))
                && test$read.compareAndSet(false,true)) {
            System.out.println("FOREIGN_OBSERVER lookup=true");
        }
    }

    @Inject(method="warnIfReadOutsideWriteZone",at=@At("HEAD"))
    private void onRead(int x, int z, CallbackInfo ci) {
        boolean center = x == centerChunkX && z == centerChunkZ;
        if ((center ? test$center : test$neighbor).compareAndSet(false,true)) {
            System.out.println("FOREIGN_OBSERVER center="+center);
        }
    }
}
