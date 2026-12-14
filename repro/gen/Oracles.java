package gen;

import java.util.List;
import net.minecraft.core.IdMapper;
import net.minecraft.world.level.chunk.Strategy;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;

public final class Oracles {
    private static int bits(float f){return Float.floatToRawIntBits(f);}
    public static String check() throws Exception {
        var cls=Beardifier.class;
        var ref=cls.getDeclaredMethod("getBeardContribution",int.class,int.class,int.class,int.class);ref.setAccessible(true);
        var one=new Beardifier(List.of(),List.of(new JigsawJunction(0,0,0,0,StructureTemplatePool.Projection.RIGID)),new BoundingBox(-999,-999,-999,999,999,999));
        var mixed=new Beardifier(List.of(new Beardifier.Rigid(new BoundingBox(-7,-3,-8,3,4,9),TerrainAdjustment.BEARD_THIN,1),new Beardifier.Rigid(new BoundingBox(3,-9,-1,12,13,8),TerrainAdjustment.BEARD_BOX,-2)),List.of(new JigsawJunction(2,2,-1,0,StructureTemplatePool.Projection.RIGID)),new BoundingBox(-999,-999,-999,999,999,999));
        int tested=0;
        for(int x=-14;x<15;x++)for(int y=-14;y<15;y++)for(int z=-14;z<15;z++) {
            float expected=0f+(float)ref.invoke(null,x,y,z,y)*0.4f;
            if(bits(expected)!=bits(one.sampleValue(null,x,y,z)))throw new AssertionError("junction "+x+"/"+y+"/"+z);
            float first=(float)ref.invoke(null,dist(x,-7,3),y+2,dist(z,-8,9),y+2);
            float second=(float)ref.invoke(null,dist(x,3,12),dist(y,-11,13),dist(z,-1,8),y+11);
            float last=(float)ref.invoke(null,x-2,y-2,z+1,y-2);
            float want=0f+first*0.8f+second*0.8f+last*0.4f;
            if(bits(want)!=bits(mixed.sampleValue(null,x,y,z)))throw new AssertionError("mixed "+x+"/"+y+"/"+z);
            tested++;
        }
        String msg="kernel + mixed raw float bits: "+tested+" positions each\n";
        msg+="delayed palette reads, values & packed streams: "+paletteRoundTrips()+"\n";
        msg+="pack() thread-allocated bytes per nonuniform block section: "+packCost()+"\n";
        return msg;
    }
    private static volatile Object sink;
    static long packCost() {
        var ids=new IdMapper<Object>();
        ids.add(new Object()); ids.add(new Object());
        var strategy=Strategy.createForBlockStates(ids);
        var section=new PalettedContainer<>(ids.byId(0),strategy);
        section.set(4,5,6,ids.byId(1));
        var threads=(com.sun.management.ThreadMXBean)java.lang.management.ManagementFactory.getThreadMXBean();
        for(int i=0;i<1000;i++)sink=section.pack(strategy);
        long at=threads.getCurrentThreadAllocatedBytes();
        for(int i=0;i<2000;i++)sink=section.pack(strategy);
        return (threads.getCurrentThreadAllocatedBytes()-at)/2000;
    }
    static String paletteRoundTrips() throws Exception {
        var ids=new IdMapper<Object>();
        for(int i=0;i<512;i++)ids.add(new Object());
        var digest=java.security.MessageDigest.getInstance("SHA-256");
        for(var strategy:List.of(Strategy.createForBlockStates(ids),Strategy.createForNoiseBiomes(ids),Strategy.createForBiomes(ids))) {
            var pending=new java.util.ArrayList<PalettedContainerRO.PackedData<Object>>();
            int n=strategy.entryCount(),side=n==64?4:16;
            int[] sizes={1,2,5,11,1,63,256,300,7,1};
            for(int size:sizes){
                var source=new PalettedContainer<>(ids.byId(0),strategy);
                for(int k=0;k<n;k++)source.set(k%side,k/(side*side),k/side%side,ids.byId((k*17+3)%size));
                int[] observed=new int[512];
                source.count((item,num)->{
                    int id=ids.getId(item);
                    if(observed[id]!=0)throw new AssertionError("duplicate palette id "+id);
                    observed[id]=num;
                    digest.update(java.nio.ByteBuffer.allocate(8).putInt(id).putInt(num).array());
                });
                for(int k=0;k<n;k++)observed[(k*17+3)%size]--;
                for(int delta:observed)if(delta!=0)throw new AssertionError("wrong count: "+size);
                pending.add(source.pack(strategy));
            }
            for(int i=pending.size()-1;i>=0;i--) {
                var data=pending.get(i);
                for(Object obj:data.paletteEntries())digest.update(java.nio.ByteBuffer.allocate(4).putInt(ids.getId(obj)).array());
                long[] packed=data.storage().map(java.util.stream.LongStream::toArray).orElse(null);
                if(packed!=null)for(long word:packed)digest.update(java.nio.ByteBuffer.allocate(8).putLong(word).array());
                var copy=new PalettedContainerRO.PackedData<>(data.paletteEntries(),packed==null?java.util.Optional.empty():java.util.Optional.of(java.util.Arrays.stream(packed)),data.bitsPerEntry());
                var restored=PalettedContainer.unpack(strategy,copy).getOrThrow();
                for(int k=0;k<n;k++)if(restored.get(k%side,k/(side*side),k/side%side)!=ids.byId((k*17+3)%sizes[i]))throw new AssertionError("palette "+n+" "+i+" at "+k);
            }
        }
        return java.util.HexFormat.of().formatHex(digest.digest());
    }
    private static int dist(int n,int lo,int hi){return Math.max(0,Math.max(lo-n,n-hi));}
}
