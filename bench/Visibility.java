package latency;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;

public final class Visibility {
    static final ChunkPos POS=new ChunkPos(-1,255);
    static int stage=0, round, first, immediate, endTick, maxTicks, afterTick;
    static UUID id;
    static boolean saw, pending;
    public static void afterTickets(ServerChunkCache cache) {
        if(stage!=2 || !(cache.getLevel() instanceof ServerLevel world) || world.dimension()!=Level.OVERWORLD || !world.getServer().isSameThread())return;
        if(saw || cache.hasChunk(POS.x(),POS.z()))return;
        saw=true;first=world.getServer().getTickCount();
        if(world.getEntity(id)!=null)immediate++;
    }
    public static void afterTick(ServerLevel world) throws Exception {
        if(stage==3 || world.dimension()!=Level.OVERWORLD || !Files.exists(Path.of("test-rings")))return;
        var cache=world.getChunkSource();var manager=world.getEntityManager();
        switch(stage) {
            case 0 -> {cache.addTicketWithRadius(TicketType.DRAGON,POS,2);stage++;}
            case 1 -> {
                if(!world.areEntitiesLoaded(POS.pack()) || !manager.isTicking(POS))return;
                if(id==null) {
                    var e=new ItemEntity(world,-1.5,311,4095.5,new ItemStack(Items.PAPER,7));
                    e.setNoGravity(true);e.setDeltaMovement(0,0,0);
                    if(!world.addFreshEntity(e))throw new AssertionError("spawn");id=e.getUUID();
                }
                if(!(world.getEntity(id) instanceof ItemEntity i) || i.isRemoved() || !i.getItem().is(Items.PAPER) || i.getItem().getCount()!=7 || !i.chunkPosition().equals(POS)) throw new AssertionError("lost item after round "+round);
                if(round==16) {
                    stage=3;
                    Files.writeString(Path.of("rings-ok"),"restored="+round+", visibleAfterTicketUpdate="+immediate+", visibleAtTickEnd="+endTick+", visibleAfterAnotherTick="+afterTick+", maxTicksToClearUUID="+maxTicks);
                    return;
                }
                saw=false;pending=false;stage=2;cache.removeTicketWithRadius(TicketType.DRAGON,POS,2);
            }
            case 2 -> {
                if(!saw)return;
                int ticks=world.getServer().getTickCount()-first;
                if(world.getEntity(id)!=null) {
                    if(ticks==0)endTick++;
                    if(ticks>0 && !pending){pending=true;afterTick++;}
                    return;
                }
                if(manager.isLoaded(id)||world.areEntitiesLoaded(POS.pack()))return;
                maxTicks=Math.max(maxTicks,ticks);
                round++;stage=1;cache.addTicketWithRadius(TicketType.DRAGON,POS,2);
            }
        }
    }
}
