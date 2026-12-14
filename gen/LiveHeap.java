package gen.hooks;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Optional separate memory run. At HEAD of the next tick the previous interval is
 * over, the verification digest hasn't allocated anything and all tickets remain. */
@Mixin(ServerLevel.class)
abstract class LiveHeap {
    @Unique private boolean measuredLiveHeap;
    @Inject(method="tick", at=@At("HEAD"))
    private void measureLive(BooleanSupplier running, CallbackInfo ci) throws Exception {
        if (measuredLiveHeap || ((ServerLevel)(Object)this).dimension()!=Level.OVERWORLD || !Files.exists(Path.of("interval.end"))) return;
        measuredLiveHeap=true;
        var memory=ManagementFactory.getMemoryMXBean();
        var collectors=ManagementFactory.getGarbageCollectorMXBeans();
        long before=0, after=0;
        for (var gc:collectors) before+=gc.getCollectionCount();
        long used=memory.getHeapMemoryUsage().getUsed();
        System.gc();
        var live=memory.getHeapMemoryUsage();
        for (var gc:collectors) after+=gc.getCollectionCount();
        if(after<=before)throw new AssertionError("No explicit GC recorded");
        long holders=((ServerLevel)(Object)this).getChunkSource().getLoadedChunksCount();
        Files.writeString(Path.of("retained.csv"),"holders,before,after,committed,max,gcs\n"+holders+","+used+","+live.getUsed()+","+live.getCommitted()+","+live.getMax()+","+(after-before)+"\n");
    }
}
