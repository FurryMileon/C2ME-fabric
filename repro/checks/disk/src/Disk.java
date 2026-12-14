package replay;

import com.ishland.c2me.rewrites.chunksystem.common.*;
import com.ishland.c2me.rewrites.chunksystem.common.ducks.IChunkSystemAccess;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.server.level.ServerLevel;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.nio.file.*;

public final class Disk {
    static final ChunkPos POS = new ChunkPos(-6411, 5333);
    static final CompletableFuture<Void> allow = new CompletableFuture<>();
    static final AtomicInteger callbacks = new AtomicInteger();
    static volatile boolean holding;
    static volatile int drops;
    static volatile int phase;
    static Object payload;
    static boolean retained;

    public static CompletionStage<?> gate(ChunkLoadingContext context, CompletionStage<?> light) {
        if (!context.holder().getKey().equals(POS) || phase != 2) return light;
        holding = true;
        return light.thenCompose(unused -> allow);
    }
    public static void beforeDrop(ChunkLoadingContext context) {
        if (context.holder().getKey().equals(POS) && phase == 3) drops++;
    }
    public static void tick(ServerLevel world) throws Exception {
        if (phase == 5) return;
        var system = ((IChunkSystemAccess) world.getChunkSource().chunkMap).c2me$getTheChunkSystem();
        var disk = NewChunkStatus.DISK;
        var holder = system.getHolder(POS);
        switch (phase) {
            case 0 -> {
                if (!Files.exists(Path.of("probe-disk"))) return;
                if (holder != null) throw new AssertionError("not cold");
                system.addTicket(POS, disk, callbacks::incrementAndGet);
                phase++;
            }
            case 1 -> {
                if (callbacks.get() != 1 || holder.isBusy()) return;
                payload = holder.getItem().get().chunk();
                if (payload == null) throw new AssertionError("initial payload missing");
                phase++;
                system.removeTicket(POS, disk);
            }
            case 2 -> {
                if (!holding) return;
                try {
                    if (holder == null || !holder.isBusy()) throw new AssertionError("missed race");
                    system.addTicket(POS, disk, callbacks::incrementAndGet);
                    if (holder.getTargetStatus() != disk) throw new AssertionError("not DISK");
                    phase++;
                } finally { allow.complete(null); }
            }
            case 3 -> {
                if (holder == null || holder.isBusy() || callbacks.get() < 2) return;
                if (holder.getStatus() != disk || callbacks.get() != 2) throw new AssertionError("reissue");
                retained = holder.getItem().get().chunk() == payload;
                phase++;
                system.removeTicket(POS, disk);
            }
            case 4 -> {
                if (holder != null) return;
                Files.writeString(Path.of("disk-result"), drops+" "+retained+" "+callbacks.get());
                phase++;
            }
        }
    }
}
