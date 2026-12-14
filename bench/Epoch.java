package latency;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.EntityPersistentStorage;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;

public class Epoch {
    public static ServerLevel level;
    public static CompletableFuture<Void> stale;
    public static boolean observed;
    public static final java.util.List<CompletableFuture<? extends net.minecraft.world.level.entity.ChunkEntities<?>>> loads=new java.util.ArrayList<>();

    // A failed speculative read must never leave an ordinary load PENDING.
    @SuppressWarnings({"unchecked","rawtypes"})
    public static void failReadAhead(ServerLevel world) throws Exception {
        Object manager=world.getEntityManager();
        Object access=manager.getClass().getMethod("getDataAccess").invoke(manager);
        var reads=java.util.Arrays.stream(access.getClass().getDeclaredFields())
                .filter(f->f.getName().contains("c2me$reads")).findFirst().orElseThrow();
        reads.setAccessible(true);
        var map=(Long2ObjectMap)reads.get(access);
        for(int i=0;i<2;i++){
            var pos=new ChunkPos(10100,10401+i);
            var broken=new CompletableFuture<>();
            map.put(pos.pack(),broken);
            if(i==0)broken.completeExceptionally(new IllegalStateException("before-use"));
            var read=((EntityPersistentStorage<?>)access).loadEntities(pos);
            if(i==1)broken.completeExceptionally(new IllegalStateException("after-use"));
            if(map.containsKey(pos.pack()))throw new AssertionError("stale prefetch retained");
            loads.add(read);
        }
    }
}
