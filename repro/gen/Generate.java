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
    private static int edge, width, warmup, count, tile, next, since, finalizeAt;
    private static long cpu, main, alloc, start, gc, peak;
    private static Recording recording;
    private static volatile boolean verify;
    private static final java.util.concurrent.ConcurrentHashMap<ChunkPos,String> terrain=new java.util.concurrent.ConcurrentHashMap<>();
    public static void capture(net.minecraft.world.level.chunk.ChunkAccess chunk) throws Exception {
        ChunkPos p=chunk.getPos();
        if(!verify || p.x()<2560 || p.z() < -2240 || p.x()>=2560+edge*width || p.z()>=-2240+edge*((count+width-1)/width))return;
        var sha=MessageDigest.getInstance("SHA-256");
        var data=ByteBuffer.allocate(4096*4);
        for(var s:chunk.getSections()){
            data.clear();
            for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++)data.putInt(Block.getId(s.getBlockState(x,y,z)));
            sha.update(data.array());
            for(int y=0;y<4;y++)for(int z=0;z<4;z++)for(int x=0;x<4;x++)sha.update(s.getBiome(x,y,z).unwrapKey().orElseThrow().identifier().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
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
    private static void submit(ServerLevel l) throws Exception {
        batch.clear(); next=0;
        int cx=2560+edge*(tile%width),cz=-2240+edge*(tile/width);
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
        if(count==0) {
            if(!Files.exists(Path.of("bench.start")))return;
            var args=Files.readString(Path.of("bench.start")).strip().split(",");
            edge=Integer.parseInt(args[0]);width=Integer.parseInt(args[1]);warmup=Integer.parseInt(args[2]);count=Integer.parseInt(args[3]);profile=args[4].equals("profile");
            verify=args[5].equals("verify");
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
                Files.writeString(Path.of("oracles.txt"),Oracles.check()+WorldOracle.verify(l,area.getFirst())+Parity.test(l));
            }
            for(ChunkPos p:area)l.getChunkSource().removeTicketWithRadius(TicketType.DRAGON,p,0);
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
        ByteBuffer data=ByteBuffer.allocate(4096*4+64*4);
        var registry=l.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BIOME);
        for(ChunkPos p:area){
            LevelChunk chunk=l.getChunkSource().getChunkNow(p.x(),p.z());
            if(chunk==null || !l.areEntitiesLoaded(p.pack()))throw new AssertionError("lost "+p);
            for(var s:chunk.getSections()) {
                data.clear();
                for(int y=0;y<16;y++) for(int z=0;z<16;z++)for(int x=0;x<16;x++) data.putInt(Block.getId(s.getBlockState(x,y,z)));
                for(int y=0;y<4;y++) for(int z=0;z<4;z++)for(int x=0;x<4;x++)data.putInt(registry.getId(s.getBiome(x,y,z).value()));
                digest.update(data.array());
            }
            table.append(p.x()).append('\t').append(p.z()).append('\t').append(HexFormat.of().formatHex(digest.digest())).append('\n');
        }
        return table.toString();
    }
}
