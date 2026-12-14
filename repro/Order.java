package trail;

import java.util.ArrayList;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.server.level.ServerLevel;

public final class Order {
    static final ArrayList<String> events = new ArrayList<>();
    public static ServerLevel world;
    public static int tick;
    public static boolean site(int x,int z) { return z==1 && (x==127 || x==128 || (x>=512 && x<=820 && (x-512)%28==0)); }
    public static void log(ChunkPos pos,String event) {
        if (world==null || !site(pos.x(),pos.z()))return;
        var m=world.getEntityManager();
        events.add(tick+" "+world.getGameTime()+" "+pos.x()+" "+event+" players="+world.players().size()+" ready="+m.areEntitiesLoaded(pos.pack())+" ticking="+m.isTicking(pos));
    }
    public static void dump() {
        if (events.isEmpty())return;
        for(String event:events)System.out.println("[phase-a8] "+event);
        events.clear();
    }
}
