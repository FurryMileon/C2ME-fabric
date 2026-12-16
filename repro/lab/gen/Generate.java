package gen;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.ArrayList;
import java.util.List;
import jdk.jfr.Recording;
import jdk.jfr.Configuration;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;

public final class Generate {
    private static final com.sun.management.OperatingSystemMXBean OS = (com.sun.management.OperatingSystemMXBean)ManagementFactory.getOperatingSystemMXBean();
    private static final com.sun.management.ThreadMXBean THREADS = (com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
    private static final java.lang.management.MemoryMXBean MEM = ManagementFactory.getMemoryMXBean();
    private static final StringBuilder rows = new StringBuilder("tile,full,ms,cpu_ms,main_ms,bytes,heap_abs_b,gc_ms,loaded,ticks\n");
    private static final List<ChunkPos> batch = new ArrayList<>();
    private static final List<ChunkPos> area = new ArrayList<>();
    private static boolean done, profile;
    private static int drainUntil;
    private static int edge, width, warmup, count, tile, next, since, finalizeAt;
    private static int startX = 2560, startZ = -2240;
    private static long cpu, main, alloc, start, gc, peak;
    private static Recording recording;
    private static volatile boolean verify;
    private static final java.util.concurrent.ConcurrentHashMap<ChunkPos,String> terrain=new java.util.concurrent.ConcurrentHashMap<>();
    public static void capture(net.minecraft.world.level.chunk.ChunkAccess chunk) throws Exception {
        ChunkPos p=chunk.getPos();
        if(!verify || p.x()<startX || p.z() < startZ || p.x()>=startX+edge*width || p.z()>=startZ+edge*((count+width-1)/width))return;
        var sha=MessageDigest.getInstance("SHA-256");
        var data=ByteBuffer.allocate(4096*4);
        int sectionY=chunk.getMinSectionY();
        for(var s:chunk.getSections()){
            data.clear();
            for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++)data.putInt(Block.getId(s.getBlockState(x,y,z)));
            sha.update(data.array());
            Biomes.capture(chunk,sectionY++,s,sha);
        }
        String hash=HexFormat.of().formatHex(sha.digest());
        String prev=terrain.putIfAbsent(p,hash);
        if(prev!=null&&!prev.equals(hash))throw new AssertionError("Regenerated differently "+p);
    }
    private static long gcMillis() {
        long total=0;
        for(var bean:ManagementFactory.getGarbageCollectorMXBeans()) total+=bean.getCollectionTime();
        return total;
    }
    private static final int SPACING = Integer.parseInt(System.getenv().getOrDefault("GEN_SPACING", "0"));
    private static void submit(ServerLevel l) throws Exception {
        batch.clear(); next=0;
        int stride = SPACING == 0 ? edge : SPACING;
        int cx=startX+stride*(tile%width),cz=startZ+stride*(tile/width);
        for(int x=cx;x<cx+edge;x++)for(int z=cz;z<cz+edge;z++) {
            if(l.getChunkSource().getChunkNow(x,z)!=null)throw new AssertionError("already full "+x+"/"+z);
            batch.add(new ChunkPos(x,z));
        }
        area.addAll(batch);
        if(tile==warmup) {
            if(profile){
                recording=new Recording(Configuration.getConfiguration("profile"));
                recording.setMaxSize(96L*1024*1024);
                recording.setDuration(Duration.ofSeconds(90));
                recording.enable("jdk.ExecutionSample").withPeriod(Duration.ofMillis(3));
                recording.enable("jdk.CPUTimeSample").withStackTrace().with("throttle", "2ms");
                recording.enable("jdk.CPUTimeSamplesLost");
                recording.enable("jdk.DataLoss");
                recording.enable("jdk.ObjectAllocationSample").withStackTrace().with("throttle","800/s");
                recording.start();
            }
            Files.createFile(Path.of("interval.start"));
        }
        peak=MEM.getHeapMemoryUsage().getUsed(); gc=gcMillis(); alloc=THREADS.getTotalThreadAllocatedBytes();
        cpu=OS.getProcessCpuTime(); main=THREADS.getCurrentThreadCpuTime(); since=l.getServer().getTickCount(); start=System.nanoTime();
        for(ChunkPos p:batch) l.getChunkSource().addTicketWithRadius(TicketType.DRAGON,p,0);
    }
    public static void end(ServerLevel l) throws Exception {
        if(done)return;
        if(drainUntil != 0) {
            if(l.getServer().getTickCount() >= drainUntil) {
                done=true;
                Files.createFile(Path.of("bench.done"));
            }
            return;
        }
        if(count==0) {
            if(!Files.exists(Path.of("bench.start")))return;
            var args=Files.readString(Path.of("bench.start")).strip().split(",");
            edge=Integer.parseInt(args[0]);width=Integer.parseInt(args[1]);warmup=Integer.parseInt(args[2]);count=Integer.parseInt(args[3]);profile=args[4].equals("profile");
            if(args.length>6) { startX=Integer.parseInt(args[6]); startZ=Integer.parseInt(args[7]); }
            verify=args[5].equals("verify");
            System.out.println("GEN_ROUTE " + l.dimension().identifier() + " " + startX + " " + startZ);
            submit(l);return;
        }
        if(finalizeAt>0) {
            if(l.getServer().getTickCount()<finalizeAt)return;
            Files.writeString(Path.of("checksums.tsv"),digest(l));
            if(verify) {
                var table=new StringBuilder();
                for(var p:area) {
                    var h=terrain.get(p);if(h==null)throw new AssertionError("missing terrain "+p);
                    table.append(p.x()).append('\t').append(p.z()).append('\t').append(h).append('\n');
                }
                Files.writeString(Path.of("terrain.tsv"),table);
            }
            for(ChunkPos p:area)l.getChunkSource().removeTicketWithRadius(TicketType.DRAGON,p,0);
            if ("1".equals(System.getenv("FLOW_DRAIN"))) {
                drainUntil=l.getServer().getTickCount()+160;
                return;
            }
            done=true;Files.createFile(Path.of("bench.done"));return;
        }
        peak=Math.max(peak,MEM.getHeapMemoryUsage().getUsed());
        while(next<batch.size()) {
            ChunkPos p=batch.get(next);
            if(l.getChunkSource().getChunkNow(p.x(),p.z())==null || !l.areEntitiesLoaded(p.pack()))return;
            next++;
        }
        long ms=System.nanoTime()-start, cl=OS.getProcessCpuTime()-cpu, mt=THREADS.getCurrentThreadCpuTime()-main, bytes=THREADS.getTotalThreadAllocatedBytes()-alloc;
        rows.append(tile+","+next+","+ms/1e6+","+cl/1e6+","+mt/1e6+","+bytes+","+peak+","+(gcMillis()-gc)+","+l.getChunkSource().getLoadedChunksCount()+","+(l.getServer().getTickCount()-since)+"\n");
        if(++tile<count) {submit(l);return;}
        Files.createFile(Path.of("interval.end"));
        if(recording!=null){recording.stop();recording.dump(Path.of("worldgen.jfr"));recording.close();}
        Files.writeString(Path.of("measurement.csv"),rows);
        finalizeAt=l.getServer().getTickCount()+4;
    }
    // Cold-generation comparison only. The digest and shutdown are outside the speed/allocation window.
    private static String digest(ServerLevel l) throws Exception {
        var table=new StringBuilder();
        var digest=MessageDigest.getInstance("SHA-256");
        ByteBuffer data=ByteBuffer.allocate(4096*4+Biomes.COUNT*4);
        var registry=l.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BIOME);
        for(ChunkPos p:area){
            LevelChunk chunk=l.getChunkSource().getChunkNow(p.x(),p.z());
            if(chunk==null || !l.areEntitiesLoaded(p.pack()))throw new AssertionError("lost "+p);
            for(var s:chunk.getSections()) {
                data.clear();
                for(int y=0;y<16;y++) for(int z=0;z<16;z++)for(int x=0;x<16;x++) data.putInt(Block.getId(s.getBlockState(x,y,z)));
                for(int y=0;y<Biomes.EDGE;y++)for(int z=0;z<Biomes.EDGE;z++)for(int x=0;x<Biomes.EDGE;x++)data.putInt(registry.getId(Biomes.at(s,x,y,z).value()));
                digest.update(data.array());
            }
            table.append(p.x()).append('\t').append(p.z()).append('\t').append(HexFormat.of().formatHex(digest.digest())).append('\n');
        }
        return table.toString();
    }
}
