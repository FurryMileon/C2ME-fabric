package bench;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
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
    static final String[] modes = {"dense", "scatter", "new"};
    static final StringBuilder csv = new StringBuilder("round,mode,chunks,ms,cpu_ms,server_ms,main_mb,ticks,ready_tick,all_entity_tick,early_count,tick_ns,hot_count,hot_ns,hot_bytes,visible_early\n");
    static final List<ChunkPos> centers = new ArrayList<>();
    static final List<ChunkPos> targets = new ArrayList<>();
    static boolean seed, running, done;
    static int rounds, round, mode, radius, firstReady, started, cooldown;
    static long early, visibleEarly, start, cpu, thread, alloc;
    static UUID[] ids;
    static List<Long> costs = new ArrayList<>();

    public static void before(ServerLevel world) {
        if (done) return;
        world.resetEmptyTime();
        if (!running || seed) return;
        for (int i=0; i<targets.size(); i++) {
            ChunkPos pos=targets.get(i);
            if (world.isPositionTickingWithEntitiesLoaded(pos.pack()) && !world.getEntityManager().isTicking(pos)) early |= 1L<<i;
            if (mode!=2 && world.getEntity(ids[i])!=null && !world.getEntityManager().isTicking(pos)) visibleEarly |= 1L<<i;
        }
    }

    static void begin(ServerLevel world) {
        int x=1024+round*32, z=1024+mode*64;
        centers.clear(); targets.clear(); costs.clear();
        radius=mode==1 ? 2 : 5;
        if (mode==1) {
            for (int i=-1;i<=1;i++) for(int j=-1;j<=1;j++) centers.add(new ChunkPos(x+7*i,z+7*j));
            targets.addAll(centers);
        } else {
            centers.add(new ChunkPos(x,z));
            for (int i=-3;i<=3;i++) for(int j=-3;j<=3;j++) targets.add(new ChunkPos(x+i,z+j));
        }
        ids=new UUID[targets.size()];
        for(int i=0;i<ids.length;i++) {
            long p=targets.get(i).pack();
            if(world.areEntitiesLoaded(p)) throw new AssertionError("Not cold: "+p);
            ids[i]=new UUID(0x4fae425e36294326L,p);
        }
        firstReady=0; early=0; visibleEarly=0; running=true; started=world.getServer().getTickCount();
        alloc=THREAD.getCurrentThreadAllocatedBytes(); thread=THREAD.getCurrentThreadCpuTime(); cpu=OS.getProcessCpuTime(); start=System.nanoTime();
        for(var pos:centers) world.getChunkSource().addTicketWithRadius(TicketType.DRAGON,pos,radius);
    }

    public static void after(ServerLevel world) throws Exception {
        if (done) return;
        if (!running) {
            if (rounds==0) {
                if(!Files.exists(Path.of("bench.start"))) return;
                String[] args=Files.readString(Path.of("bench.start")).strip().split(",");
                seed=args[0].equals("seed"); rounds=Integer.parseInt(args[1]);
            }
            if(cooldown>0) {cooldown--;return;}
            begin(world);
            return;
        }
        var server=world.getServer(); int tick=server.getTickCount()-started;
        if (tick>1) {
            long[] times=server.getTickTimesNanos();
            costs.add(times[(server.getTickCount()-1)%times.length]);
        }
        if (System.nanoTime()-start>30_000_000_000L) throw new AssertionError("timeout round="+round+" mode="+mode);
        boolean ready=true, moved=true;
        for(int i=0;i<ids.length;i++) {
            var p=targets.get(i);
            if(!world.areEntitiesLoaded(p.pack()) || !world.getEntityManager().isTicking(p)) ready=false;
            if(!seed && mode!=2 && (!(world.getEntity(ids[i]) instanceof ItemEntity item) || item.tickCount==0)) moved=false;
        }
        if(!ready)return;
        if(firstReady==0)firstReady=tick;
        if(!moved)return;
        long wall=System.nanoTime()-start, proc=OS.getProcessCpuTime()-cpu;
        long main=THREAD.getCurrentThreadCpuTime()-thread, size=THREAD.getCurrentThreadAllocatedBytes()-alloc;
        if(seed) {
            for(int i=0;i<ids.length;i++) {
                var p=targets.get(i);
                var item=new ItemEntity(world,p.getMiddleBlockX()+0.5,64,p.getMiddleBlockZ()+0.5,new ItemStack(Items.PAPER,7),0,0,0);
                item.setNoGravity(true); item.setUUID(ids[i]); item.setUnlimitedLifetime();
                if(!world.addFreshEntity(item))throw new AssertionError("seed item");
            }
        }
        // A separate, already active lookup measurement. Outside the activation window.
        int n=0, ok=0;
        long hot=System.nanoTime(), bytes=THREAD.getCurrentThreadAllocatedBytes();
        if(!seed && mode==0) {
            for(int r=0;r<200;r++) for(int j=0;j<targets.size();j++) {
                if(world.isPositionTickingWithEntitiesLoaded(targets.get(j).pack()))ok++;
                n++;
            }
            if(ok!=n)throw new AssertionError("active block readiness");
        }
        bytes=THREAD.getCurrentThreadAllocatedBytes()-bytes; hot=System.nanoTime()-hot;
        csv.append(round+","+modes[mode]+","+ids.length+","+wall/1e6+","+proc/1e6+","+main/1e6+","+size/1e6+","+tick+","+firstReady+","+(mode==2 ? -1 : tick)+","+Long.bitCount(early)+",");
        for(long cost:costs)csv.append(cost).append(':');
        csv.append(","+n+","+hot+","+bytes+","+Long.bitCount(visibleEarly)+"\n");
        for(var pos:centers)world.getChunkSource().removeTicketWithRadius(TicketType.DRAGON,pos,radius);
        running=false;cooldown=3;
        if(++mode==(seed ? 2 : 3)) {mode=0;round++;}
        if(round==rounds) {
            Files.writeString(Path.of("measurement.csv"),csv);
            Files.createFile(Path.of("bench.done"));done=true;
        }
    }
}
