import jdk.jfr.consumer.*;
import java.util.*;
import java.util.regex.*;
import java.nio.file.*;
public class Hot {
 static class S {
   HashMap<String,Long> r=new HashMap<>();long n=0;
   void add(String k,long w){r.merge(k,w,Long::sum);}
   void print(String heading,long total,int lim) {
     System.out.printf("%s / %d%n",heading,total);
     r.entrySet().stream().sorted((a,b)->Long.compare(b.getValue(),a.getValue())).limit(lim).forEach(e->System.out.printf("%5.2f %s%n",100.0*e.getValue()/total,e.getKey()));
   }
 }
 static String simple(String n){int i=n.lastIndexOf('.');return n.substring(i+1);}
 static String frame(RecordedFrame f){var m=f.getMethod();return simple(m.getType().getName())+"."+m.getName().replaceAll("(wrapOperation|handler|redirect)\\$.*\\$","~");}
 public static void main(String[] args)throws Exception {
  S leaves=new S(), lines=new S(), callers=new S(), modules=new S(),alloc=new S(),traces=new S(),locks=new S(),threads=new S();
  Pattern select=Pattern.compile(System.getProperty("select","."));int lim=Integer.getInteger("limit",20);long cpu=0,bytes=0,ms=0,cut=0,miss=0;
  for(String path:args)try(var rf=new RecordingFile(Path.of(path))){while(rf.hasMoreEvents()){
    var e=rf.readEvent();var type=e.getEventType().getName();boolean sample=type.equals("jdk.ExecutionSample")||type.equals("jdk.NativeMethodSample");boolean allocation=type.equals("jdk.ObjectAllocationSample");boolean monitor=type.equals("jdk.JavaMonitorEnter");if(!sample&&!allocation&&!monitor)continue;
    if(e.getStackTrace()==null||e.getStackTrace().getFrames().isEmpty()){miss++;continue;}
    if(e.getStackTrace().isTruncated())cut++;
    var fs=e.getStackTrace().getFrames();List<String> stack=new ArrayList<>();boolean match=false;String first="";
    for(var f:fs){if(f.getMethod()==null)continue;String n=frame(f);if(first.isEmpty() && (f.getMethod().getType().getName().startsWith("net.minecraft.")||f.getMethod().getType().getName().startsWith("com.ishland."))) first=n;stack.add(n);if(select.matcher(n).find())match=true;}
    if(stack.isEmpty()||!match)continue;
    if(sample){cpu++;var t=e.getThread("sampledThread");threads.add(t==null?"?":t.getJavaName().replaceAll("[0-9]+","*"),1);leaves.add(first.isEmpty()?stack.getFirst():first,1);lines.add(stack.getFirst()+":"+fs.getFirst().getLineNumber(),1);for(String s:new HashSet<>(stack))callers.add(s,1);
       modules.add(stack.stream().filter(s->s.matches(".*(OreFeature\\.|Beardifier|Aquifer|NoiseBasedChunkGenerator|TerrainGenerator|PlacedFeature|ChunkSerializer|Feature\\.|TheChunkSystem|getChunkFuture|NoiseChunk\\.|SurfaceSystem|ChunkMap|LevelChunkSection|ChunkAccess|Density|NewChunkHolder|StructureStart|ItemHolder|StatusAdvancingScheduler|ChunkStep|WorldGenRegion|Palette|MaterialRule).*" )).findFirst().orElse("other"),1);
    } else if(allocation){long w=e.getLong("weight");bytes+=w;String klass=e.getClass("objectClass").getName();alloc.add(simple(klass)+" "+first,w);traces.add(simple(klass)+" "+String.join("<",stack.subList(0,Math.min(6,stack.size()))),w);}
    else if(monitor){long d=e.getDuration().toNanos();ms+=d;locks.add(stack.getFirst(),d);}
  }}
  System.out.println("cpu="+cpu+" allocation="+bytes+" truncated="+cut+" missing="+miss);
  threads.print("threads",cpu,6);leaves.print("first application frame",cpu,lim);lines.print("line",cpu,lim);callers.print("inclusive",cpu,lim*3);modules.print("modules",cpu,lim);alloc.print("alloc",bytes,lim);traces.print("alloc trace",bytes,lim);locks.print("monitors",ms,5);
 }
}
