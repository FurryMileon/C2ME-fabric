package bench;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;

public final class Activation {
    static final com.sun.management.OperatingSystemMXBean OS = (com.sun.management.OperatingSystemMXBean)ManagementFactory.getOperatingSystemMXBean();
    static final com.sun.management.ThreadMXBean THREAD = (com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
    static final StringBuilder csv = new StringBuilder("round,mode,chunks,ring,full_tick,ready_tick,ticks,ms,cpu_ms,server_ms,main_mb,visible_early,unload_ticks,unload_ms,cycle_ms,cycle_cpu_ms,cycle_main_ms,cycle_alloc_mb\n");
    static final ArrayList<ChunkPos> centers=new ArrayList<>(), targets=new ArrayList<>(), ring=new ArrayList<>();
    static UUID[] ids;
    static boolean seed,done,started,unloading;
    static int rounds, round, stage, radius, cooldown, firstTick, fullTick, readyTick, movedTick;
    static long start, cpu, main, alloc, early, activated, loadCpu, loadMain, loadAlloc, seriesCpu;

    static void start(ServerLevel w) {
        centers.clear(); targets.clear(); ring.clear();
        int x=1024+round*32, z=1024+stage*64;
        if(stage==0) centers.add(new ChunkPos(x,z));
        else for(int a=-1;a<=1;a++) for(int b=-1;b<=1;b++) centers.add(new ChunkPos(x+a*7,z+b*7));
        radius=stage==0?5:2;
        for (ChunkPos c:centers) {
            for(int a=-radius;a<=radius;a++) for(int b=-radius;b<=radius;b++) {
                ChunkPos p=new ChunkPos(c.x()+a,c.z()+b);
                if (w.areEntitiesLoaded(p.pack()) || w.getChunkSource().getChunkNow(p.x(),p.z())!=null) throw new AssertionError("Not cold "+p);
                ring.add(p);
                if(Math.max(Math.abs(a),Math.abs(b))<=radius-2) targets.add(p);
            }
        }
        ids=new UUID[targets.size()];
        for(int i=0;i<ids.length;i++) ids[i]=new UUID(0x4fae425e36294326L, targets.get(i).pack());
        early=0; fullTick=readyTick=movedTick=0; started=true; firstTick=w.getServer().getTickCount();
        if (round==3 && stage==0) seriesCpu=OS.getProcessCpuTime();
        cpu=OS.getProcessCpuTime(); main=THREAD.getCurrentThreadCpuTime(); alloc=THREAD.getCurrentThreadAllocatedBytes(); start=System.nanoTime();
        for(var p:centers) w.getChunkSource().addTicketWithRadius(TicketType.DRAGON,p,radius);
    }

    public static void before(ServerLevel w) {
        if(done) return;
        w.resetEmptyTime();
        if(!started || seed || unloading || movedTick!=0) return;
        for(int i=0;i<ids.length;i++) if(w.getEntity(ids[i])!=null && !w.getEntityManager().isTicking(targets.get(i))) early|=1L<<i;
    }

    public static void after(ServerLevel w) throws Exception {
        if(done) return;
        if(!started) {
            if(rounds==0) {
                if(!Files.exists(Path.of("bench.start"))) return;
                var args=Files.readString(Path.of("bench.start")).strip().split(",");
                seed=args[0].equals("seed"); rounds=Integer.parseInt(args[1]);
            }
            if (cooldown>0) {cooldown--;return;}
            start(w);return;
        }
        int ticks=w.getServer().getTickCount()-firstTick;
        if(System.nanoTime()-start>25_000_000_000L) throw new AssertionError("Stalled round "+round+" stage="+stage+" unloading="+unloading+" first="+readyTick);
        if(!unloading) {
            boolean full=true,ready=true,moved=true;
            for(int i=0;i<ids.length;i++) {
                var p=targets.get(i);
                if(fullTick==0 && w.getChunkSource().getChunkNow(p.x(),p.z())==null) full=false;
                if(!w.areEntitiesLoaded(p.pack()) || !w.getEntityManager().isTicking(p)) ready=false;
                if(!seed) {
                    if(w.getEntity(ids[i]) instanceof ItemEntity item) {
                        if(item.isRemoved() || !item.getItem().is(Items.PAPER) || item.getItem().getCount()!=7 || !item.chunkPosition().equals(p)) throw new AssertionError("Changed payload "+ids[i]);
                        if(item.tickCount==0) moved=false;
                    } else moved=false;
                }
            }
            if(full && fullTick==0) fullTick=ticks;
            if(ready && readyTick==0) readyTick=ticks;
            if(!ready || !moved || !full) return;
            if(movedTick==0) {
                movedTick=ticks; activated=System.nanoTime(); loadCpu=OS.getProcessCpuTime()-cpu;
                loadMain=THREAD.getCurrentThreadCpuTime()-main;loadAlloc=THREAD.getCurrentThreadAllocatedBytes()-alloc;
            }
            // Compare the same work even if not all outer chunks were ready for the first item tick.
            for(var p:ring) if(!w.areEntitiesLoaded(p.pack()) || w.getChunkSource().getChunkNow(p.x(),p.z())==null) return;
            if(seed) {
                for(int i=0;i<ids.length;i++) {
                    var p=targets.get(i);
                    var item=new ItemEntity(w,p.getMiddleBlockX()+0.5,310,p.getMiddleBlockZ()+0.5,new ItemStack(Items.PAPER,7),0,0,0);
                    item.setUUID(ids[i]); item.setNoGravity(true); item.setUnlimitedLifetime();
                    if(!w.addFreshEntity(item)) throw new AssertionError("Could not create "+ids[i]);
                }
            }
            for(var p:centers) w.getChunkSource().removeTicketWithRadius(TicketType.DRAGON,p,radius);
            unloading=true;return;
        }
        for(var id:ids) if(w.getEntityManager().isLoaded(id) || w.getEntity(id)!=null) return;
        for(var p:ring) if(w.areEntitiesLoaded(p.pack()) || w.getChunkSource().getChunkNow(p.x(),p.z())!=null) return;
        long end=System.nanoTime(),totalCpu=OS.getProcessCpuTime()-cpu,totalMain=THREAD.getCurrentThreadCpuTime()-main,totalAlloc=THREAD.getCurrentThreadAllocatedBytes()-alloc;
        csv.append(round+","+(stage==0?"dense":"scatter")+","+ids.length+","+ring.size()+","+fullTick+","+readyTick+","+movedTick+","+(activated-start)/1e6+","+loadCpu/1e6+","+loadMain/1e6+","+loadAlloc/1e6+","+Long.bitCount(early)+","+(ticks-movedTick)+","+(end-activated)/1e6+","+(end-start)/1e6+","+totalCpu/1e6+","+totalMain/1e6+","+totalAlloc/1e6+"\n");
        started=unloading=false; cooldown=2;
        if(++stage==2){stage=0;round++;}
        if(round==rounds){
            Files.writeString(Path.of("measurement.csv"),csv);
            Files.writeString(Path.of("series-start-ns"),Long.toString(seriesCpu));
            Files.createFile(Path.of("bench.done"));
            done=true;
        }
    }
}
