package audit;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.ChunkPos;
public final class Point {
    public static final ChunkPos POS=new ChunkPos(-1471,4521);
    public static final AtomicBoolean injected=new AtomicBoolean();
    public static final CompletableFuture<ChunkAccess> stage=new CompletableFuture<>();
}
