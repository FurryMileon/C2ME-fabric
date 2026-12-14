package gen;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.LongFunction;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.IdMapper;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.storage.*;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.densityfunction.*;
import net.minecraft.world.level.levelgen.densityfunction.generator.*;
import net.minecraft.world.level.levelgen.densityfunction.op.RangeChoiceFunction;
import net.minecraft.world.level.levelgen.structure.*;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;

public class WorldOracle {
    static String verify(ServerLevel level, ChunkPos first) throws Exception {
        return "biome positions: "+biomes(level,first)+"\ndensity raw bits: "+density()+"\nblending: "+blending(level)+"\n";
    }
    static int biomes(ServerLevel level, ChunkPos first) throws Exception {
        var chunk=level.getChunkSource().getChunkNow(first.x(),first.z());
        int x=first.x()*16, z=first.z()*16, total=0;
        var r=level.registryAccess().lookupOrThrow(Registries.BIOME);
        var ids=new IdMapper<Holder<Biome>>();
        for(var k:List.of(Biomes.PLAINS,Biomes.DESERT,Biomes.FOREST)) ids.add(r.getOrThrow(k));
        var palette=new PalettedContainer<>(ids.byId(0),Strategy.createForBiomes(ids));
        for(int k=0;k<5;k++){
            boolean uniform=k==0;
            var resolver=new CachedChunkBiomeResolver(chunk,(a,b,c)->ids.byId(uniform?0:Math.floorMod(a*13+b*7+c*17,3)),0x910222449L*k);
            if(k==1){var f=resolver.getClass().getDeclaredField("fiddle");f.setAccessible(true);Arrays.fill((double[])f.get(resolver),0.0);}
            for(int section=0;section<chunk.getSectionsCount();section++){
                int y=chunk.getMinY()+16*section;
                var resolved=resolver.fillSection(palette,x,y,z);
                for(int dx=0;dx<16;dx++)for(int dz=0;dz<16;dz++)for(int dy=0;dy<16;dy++) {
                    if(resolved.get(dx,dy,dz)!=resolver.getBiome(x+dx,y+dy,z+dz))throw new AssertionError("biome "+k+" "+dx+"/"+(y+dy)+"/"+dz);
                    total++;
                }
            }
        }
        return total;
    }
    static int density(){
        var samplers=new ArrayList<DensitySampler>();
        var pieces=new ArrayList<Beardifier.Rigid>();
        for(var mode:TerrainAdjustment.values()) for(int d:new int[]{-7,1,5,23})
            pieces.add(new Beardifier.Rigid(new BoundingBox(-4,-3,-3,2,5,8),mode,d));
        var joins=List.of(new JigsawJunction(-1,-2,2,0,StructureTemplatePool.Projection.RIGID),new JigsawJunction(8,3,-6,0,StructureTemplatePool.Projection.RIGID));
        samplers.add(new Beardifier(pieces,joins,new BoundingBox(-21,-26,-23,19,40,20)));
        var clipped=new Beardifier(pieces,joins,new BoundingBox(-9,-5,-11,10,4,8));
        samplers.add(clipped);
        samplers.add(new Beardifier(List.of(),List.of(),null));
        var c0=new GradientFunction.Coordinate.Absolute(-7);
        var c1=new GradientFunction.Coordinate.Absolute(19);
        for(var axis:Direction.Axis.values())for(var mode:TilingMode.values())for(int direction:new int[]{1,-1}){
            var grad=new GradientFunction(axis,mode,c0,c1,-7*direction,19*direction);
            var second=new GradientFunction(Direction.Axis.Z,mode,c1,c0,1.2f,-0.6f);
            samplers.add(grad.compileSampler(null));
            var slice=new net.minecraft.world.level.levelgen.densityfunction.op.SliceFunction(Direction.Axis.X,6,
                    new net.minecraft.world.level.levelgen.densityfunction.op.SliceFunction(Direction.Axis.Z,-8,grad));
            samplers.add(new RangeChoiceFunction(slice,-2f,5f,second,new ConstantFunction(-0f)).compileSampler(null));
            for(float lo:new float[]{-100f,-4f,9f,100f}){
                samplers.add(new RangeChoiceFunction(grad,lo,lo+16f,second,new ConstantFunction(-0f)).compileSampler(null));
                samplers.add(new RangeChoiceFunction(grad,lo,lo+16f,new ConstantFunction(4f),second).compileSampler(null));
            }
        }
        int n=0;
        for(var v:List.of(new DensityVolume(45,72,45,-22,-27,-22),new DensityVolume(15,13,17,-14,-11,-21,2,3,2),new DensityVolume(1,1,1,100,-500,900),new DensityVolume(4,10,2,2,-7,3))){
            var target=DensityBuffer.createUnpooled(v.size()+8);
            for(var s:samplers){
                target.fill(Float.NaN);s.sampleVolume(SamplerContext.EMPTY_UNCACHED,target.slice(v.size()),v);
                for(int x=0;x<v.sizeX();x++)for(int z=0;z<v.sizeZ();z++)for(int y=0;y<v.sizeY();y++){
                    float expected=s.sampleValue(SamplerContext.EMPTY_UNCACHED,v.blockX(x),v.blockY(y),v.blockZ(z));
                    // Vanilla rounds the lower clipping index down for a strided volume.
                    // The first sampled column/row can therefore be outside the scalar box.
                    if(s==clipped && insideBulk(v.blockX(x),-9,10,v.stepBlockX())
                            && insideBulk(v.blockY(y),-5,4,v.stepBlockY()) && insideBulk(v.blockZ(z),-11,8,v.stepBlockZ()))
                        expected=samplers.getFirst().sampleValue(SamplerContext.EMPTY_UNCACHED,v.blockX(x),v.blockY(y),v.blockZ(z));
                    float actual=target.get(v.indexUnchecked(x,y,z));
                    if(Float.floatToRawIntBits(actual)!=Float.floatToRawIntBits(expected))throw new AssertionError("density "+s.getClass()+" "+x+","+y+","+z+": "+actual+" vs "+expected);
                    n++;
                }
                if(!Float.isNaN(target.get(v.size())))throw new AssertionError("overflow");
            }
        }
        return n;
    }
    static boolean insideBulk(int pos,int min,int max,int stride){
        return pos+stride>min && pos<=max;
    }
    @SuppressWarnings("unchecked") static String blending(ServerLevel level) throws Exception {
        var c=Class.forName("com.ishland.c2me.rewrites.chunkio.common.C2MEStorageVanillaInterface");
        var ctor=c.getConstructor(RegionStorageInfo.class,Path.class,boolean.class,LongFunction.class);
        var info=new RegionStorageInfo("test",level.dimension(),"chunk");
        var method=IOWorker.class.getDeclaredMethod("createOldDataForRegion",int.class,int.class);
        method.setAccessible(true);
        var pos=new ChunkPos(-33,64);
        var other=new ChunkPos(-64,95);
        var meta=new CompoundTag();meta.putInt("DataVersion",1);meta.put("blending_data",new CompoundTag());
        var wait=new CompletableFuture<CompoundTag>();
        try(var io=(IOWorker)ctor.newInstance(info,Path.of("region-oracle"),false,null)){
            var empty=(CompletableFuture<BitSet>)method.invoke(io,-2,2);
            if(!empty.get(10,TimeUnit.SECONDS).isEmpty())throw new AssertionError("empty region");
            var accepted=io.store(pos,wait::join);
            try {
                var f=(CompletableFuture<BitSet>)method.invoke(io,-2,2);
                wait.complete(meta);
                accepted.get(10,TimeUnit.SECONDS);
                var b=f.get(10,TimeUnit.SECONDS);
                if(b.cardinality()!=1 || !b.get(31))throw new AssertionError("queued write: "+b);
            } finally {wait.complete(meta);}
            io.store(other,meta.copy()).get(10,TimeUnit.SECONDS);
            io.synchronize(true).get(10,TimeUnit.SECONDS);
        }
        try(var io=(IOWorker)ctor.newInstance(info,Path.of("region-oracle"),false,null)){
            var disk=((CompletableFuture<BitSet>)method.invoke(io,-2,2)).get(10,TimeUnit.SECONDS);
            if(!disk.get(31)||!disk.get(992)||disk.cardinality()!=2)throw new AssertionError("sparse: "+disk);
            io.store(pos,(CompoundTag)null).get(10,TimeUnit.SECONDS);
            var deleted=((CompletableFuture<BitSet>)method.invoke(io,-2,2)).get(10,TimeUnit.SECONDS);
            if(deleted.get(31)||!deleted.get(992)||deleted.cardinality()!=1)throw new AssertionError("deleted: "+deleted);
        }
        if(Arrays.stream(c.getInterfaces()).anyMatch(t->t.getSimpleName().equals("IRegionPresence"))){
            var io=(IOWorker)ctor.newInstance(info,Path.of("closing-oracle"),false,null);
            var accepted=io.store(other,meta);
            var read=io.loadAsync(other);
            io.close();
            accepted.get(5,TimeUnit.SECONDS);
            if(read.get(5,TimeUnit.SECONDS).isEmpty())throw new AssertionError("lost accepted read");
            var invoked=new java.util.concurrent.atomic.AtomicBoolean();
            for(var f:List.of(io.loadAsync(other),io.store(pos,meta),io.store(pos,()->{invoked.set(true);return meta;}),
                    io.synchronize(true),(CompletableFuture<?>)method.invoke(io,-2,2))){
                try{f.get(5,TimeUnit.SECONDS);throw new AssertionError("accepted after close");}
                catch(CancellationException ok){}
                catch(ExecutionException e){if(!(e.getCause() instanceof CancellationException))throw e;}
            }
            if(invoked.get()) throw new AssertionError("rejected supplier ran");
        }
        return "empty, pending write, sparse disk reload, delete, negative region OK";
    }
}
