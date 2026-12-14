package gen;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.LongFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.storage.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.densityfunction.*;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.condition.*;

public final class Parity {
    public static String test(ServerLevel level) throws Exception {
        return "vertical gradient decisions: "+gradients(level)+"\nblending windows: "+windows(level)+"\n"+LeaseObservations.summary()+ownerProbe(level);
    }

    @SuppressWarnings("unchecked")
    private static String ownerProbe(ServerLevel level) throws Exception {
        Class<?> caching=Class.forName("com.ishland.c2me.opts.allocs.common.ObjectCachingUtils");
        ScopedValue<SamplerContext> owner;
        try { owner=(ScopedValue<SamplerContext>)caching.getField("SURFACE_SAMPLING_CONTEXT").get(null); }
        catch(NoSuchFieldException base){return "no scoped surface owner on this build\n";}
        var allocator=(ScopedValue<java.util.function.IntFunction<DensityBuffer>>)caching.getField("POOLED_SAMPLE_BUFFER_ALLOCATOR").get(null);
        var pool=new DensityBufferPool(32);
        var local=SamplerContext.builder().useBufferArena(pool).build();
        var state=level.getChunkSource().randomState();
        var v=new DensityVolume(4,4,4,0,0,0);
        var context=new MaterialRuleContext(state.materialSystem(),state,v,state.samplersWithContext(local),level.getChunk(2560,-2240),null);
        var provider=Class.forName("net.minecraft.world.level.levelgen.material.MaterialRuleContext$PrefillableDensityGetter");
        var ctor=provider.getDeclaredConstructor(MaterialRuleContext.class,DensitySampler.Bound.class,boolean.class,DensityVolume.class);
        var prefill=provider.getDeclaredMethod("prefillIfNeeded");
        var field=provider.getDeclaredField("prefillBuffer");
        ctor.setAccessible(true);prefill.setAccessible(true);field.setAccessible(true);
        var fn=new net.minecraft.world.level.levelgen.densityfunction.generator.ConstantFunction(1.25f).compileSampler(null);
        ScopedValue.where(allocator,pool::acquire).where(owner,local).call(()->{
            var mine=ctor.newInstance(context,new DensitySampler.Bound(fn,local),false,v);
            var other=ctor.newInstance(context,new DensitySampler.Bound(fn,SamplerContext.EMPTY_UNCACHED),false,v);
            prefill.invoke(mine);prefill.invoke(other);
            var leased=(ScopedDensityBuffer)field.get(mine);
            var independent=(DensityBuffer)field.get(other);
            if(independent instanceof ScopedDensityBuffer || leased.get(0)!=1.25f)throw new AssertionError("foreign context borrowed");
            leased.close();
            try(var next=pool.acquire(v.size())) {
                next.fill(9f);
                if(independent.get(0)!=1.25f)throw new AssertionError("foreign buffer overwritten");
            }
            return null;
        });
        if(owner.isBound()||allocator.isBound())throw new AssertionError("scope leak");
        return "separate material sampling contexts: isolated after reuse\n";
    }
    private static int gradients(ServerLevel level) throws Exception {
        var state=level.getChunkSource().randomState();
        var context=new MaterialRuleContext(state.materialSystem(),state,new DensityVolume(16,384,16,-16,-64,16),state.samplersWithContext(SamplerContext.EMPTY_UNCACHED),level.getChunk(2560,-2240),null);
        var id=Identifier.parse("benchmark:vertical");
        var type=Class.forName("net.minecraft.world.level.levelgen.material.condition.VerticalGradientCondition$1");
        Constructor<?> ctor=type.getDeclaredConstructor(VerticalGradientCondition.class,MaterialRuleContext.class,int.class,int.class,PositionalRandomFactory.class);
        ctor.setAccessible(true);
        int tested=0;
        for(int[] range:List.of(new int[]{-8,9},new int[]{0,0},new int[]{12,4})) {
            int low=range[0],high=range[1];
            var condition=new VerticalGradientCondition(id,VerticalAnchor.absolute(low),VerticalAnchor.absolute(high));
            for(PositionalRandomFactory r:List.of(new XoroshiroRandomSource.XoroshiroPositionalRandomFactory(0x1234567887654321L,-87),
                    new XoroshiroRandomSource.XoroshiroPositionalRandomFactory(0,0),new LegacyRandomSource.LegacyPositionalRandomFactory(53))) {
                var predicate=(ConditionEvaluator)ctor.newInstance(condition,context,low,high,r);
                for(int x=-51;x<=51;x++)for(int z=-7;z<=7;z++) {
                    context.updateXZ(x,z,0,0);
                    for(int y=-11;y<=15;y++){
                        context.updateY(0,0,0,y);
                        boolean want=y<=low || (y<high && r.at(x,y,z).nextFloat()<Mth.map((double)y,low,high,1D,0D));
                        if(predicate.test()!=want||predicate.test()!=want)throw new AssertionError("gradient "+x+","+y+","+z);
                        tested++;
                    }
                }
            }
        }
        return tested;
    }
    private static int windows(ServerLevel level) throws Exception {
        Class<?> accessor=Class.forName("com.ishland.c2me.base.mixin.access.IBlender");
        int r=(int)accessor.getMethod("getBLENDING_CHUNK_DISTANCE_THRESHOLD").invoke(null);
        var util=Class.forName("com.ishland.c2me.rewrites.chunksystem.common.async_chunkio.BlendingInfoUtil");
        Method get=util.getMethod("getBlendingInfos",IOWorker.class,ChunkPos.class);
        var c=Class.forName("com.ishland.c2me.rewrites.chunkio.common.C2MEStorageVanillaInterface");
        var ctor=c.getConstructor(RegionStorageInfo.class,Path.class,boolean.class,LongFunction.class);
        var info=new RegionStorageInfo("test",level.dimension(),"chunk");
        var proto=new ProtoChunk(new ChunkPos(0,0),UpgradeData.EMPTY,level,level.palettedContainerFactory(),null);
        var set=proto.getClass().getMethod("setBlendingInfo",ChunkPos.class,List.class);
        var need=proto.getClass().getMethod("getNeedBlending");
        int tested=0,positive=0,negative=0;
        try(var io=(IOWorker)ctor.newInstance(info,Path.of("windows"),false,null)){
            var meta=new CompoundTag();meta.putInt("DataVersion",1);meta.put("blending_data",new CompoundTag());
            int[][] samples={{-64,-64},{-33,-32},{-32,-33},{-17,3},{-1,-1},{0,0},{0,31},{31,0},{32,32},{50,-18}};
            for(var s:samples)io.store(new ChunkPos(s[0],s[1]),meta.copy()).get(5,TimeUnit.SECONDS);
            io.synchronize(true).get(8,TimeUnit.SECONDS);
            for(int x=-66;x<=66;x+=2)for(int z=-66;z<=66;z+=2){
                var pos=new ChunkPos(x,z);
                var lists=(List<?>)((CompletionStage<?>)get.invoke(null,io,pos)).toCompletableFuture().get(10,TimeUnit.SECONDS);
                set.invoke(proto,pos,lists);
                boolean expected=false;
                for(var s:samples)if(Math.abs(s[0]-x)<=r && Math.abs(s[1]-z)<=r) expected=true;
                if(((boolean)need.invoke(proto))!=expected || io.isOldChunkAround(pos,r)!=expected)throw new AssertionError("window "+pos+" "+r);
                if(expected)positive++;else negative++;
                tested++;
            }
        }
        if(positive==0||negative==0)throw new AssertionError("missing controls");
        return tested;
    }
}
