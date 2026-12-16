package gen;

import java.util.Arrays;
import java.security.MessageDigest;
import java.util.HexFormat;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.densityfunction.*;
import net.minecraft.world.level.levelgen.densityfunction.generator.*;
import net.minecraft.world.level.levelgen.densityfunction.op.*;
import net.minecraft.world.level.levelgen.densityfunction.op.upscale.*;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import net.minecraft.world.level.levelgen.synth.SmearedPerlinNoise;
import static net.minecraft.world.level.levelgen.densityfunction.op.upscale.UpscaleFunction.Mode.*;

public final class ExtraProof implements DedicatedServerModInitializer {
    private final MessageDigest sha;
    private int count;
    public ExtraProof() throws Exception { sha=MessageDigest.getInstance("SHA-256"); }
    private void record(float value) {
        int bits=Float.floatToRawIntBits(value);
        for(int i=0;i<4;i++) sha.update((byte)(bits >> (i*8)));
        count++;
    }
    private void finish(String label) {
        System.out.println("EXTRASUM "+label+" "+count+" "+HexFormat.of().formatHex(sha.digest()));
        count=0;
    }
    private DensitySampler make(Class<?> root,Object... args) throws Exception {
        var constructor=Class.forName(root.getName()+"$Sampler").getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        return (DensitySampler)constructor.newInstance(args);
    }
    private final Upscaler.Cache cache=new Upscaler.Cache();
    private DensitySampler grid(DensitySampler value) throws Exception {
        var xz=new UpscaleFunction.Axis(INTERPOLATE_LINEAR,4);
        var y=new UpscaleFunction.Axis(INTERPOLATE_LINEAR,8);
        var up=cache.getOrCreate(INTERPOLATE_LINEAR,INTERPOLATE_LINEAR,INTERPOLATE_LINEAR,4,8,4);
        return make(UpscaleFunction.class,value,up,xz,y,xz,cache);
    }
    private static final class Custom extends PerlinNoise {
        Custom(RandomSource r) {super(r);Arrays.fill(perms,(byte)17);}
    }
    private static final class Count extends DensityBuffer {
        int calls;
        Count(int n) { super(n); }
        @Override public void addTo(int i,float a){super.addTo(i,a);calls++;}
    }
    @Override public void onInitializeServer() {
        try {
            RandomSource r=RandomSource.create(-79351236);
            for(var noise:new PerlinNoise[]{new PerlinNoise(r),new SmearedPerlinNoise(r,3.125),new SmearedPerlinNoise(r,0.095),new Custom(r)}) {
                for(int n: new int[]{1,2,4,8,19,32,76,289,911}) {
                    var v=new DensityVolume(5,n,6, -29999966,-217,802,4,7,3);
                    for(double scale:new double[]{0,0.000123,-0.625,1.275,192,229993}){
                        DensityBuffer b=DensityBuffer.createUnpooled(v.size());
                        noise.addToVolume(b,v,scale,scale*0.75f,0.675f);
                        for(int j=0;j<v.size();j++) record(b.get(j));
                        record(noise.get(-1308.125,scale,-0.25));
                        record(noise.get(-134.5,scale,0.0));
                    }
                    var custom=new Count(v.size());
                    noise.addToVolume(custom,v,0.33,2.0,0.075f);
                    if(custom.calls!=v.size()) throw new AssertionError("missing virtual writes: "+custom.calls);
                    for(int i=0;i<v.size();i++) record(custom.get(i));
                }
            }
            finish("perlin");
            var p=new NoiseFunction.Sampler(new PerlinNoise(r),0.07,0.134);
            var a=new NoiseFunction.Sampler(new PerlinNoise(r),0.12,0.1);
            var b=new NoiseFunction.Sampler(new PerlinNoise(r),0.28,0.45);
            for(int y:new int[]{8,16,113,384}) for(int dx:new int[]{0,-1712,1345}){
                var v=new DensityVolume(8,y,8,dx,-64,1796,1,1,1);
                for(var noise:new DensitySampler[]{a,new ConstantFunction.Sampler(-0f),new ConstantFunction.Sampler(Float.POSITIVE_INFINITY),new ConstantFunction.Sampler(Float.NaN),new ConstantFunction.Sampler(Float.MAX_VALUE)}){
                    var peak=new BinaryFunction.MaxSampler(new UnaryFunction.AbsSampler(grid(noise)),new UnaryFunction.AbsSampler(grid(b)),1.5f);
                    for(var branch:new DensitySampler[]{new BinaryFunction.ConstSubSampler(0.08f,peak),new BinaryFunction.AddSampler(grid(a),new BinaryFunction.ConstMulSampler(peak,1.5f))}){
                        for(float cutoff:new float[]{-3f,0f,0.21f,5f}) {
                            var root=make(RangeChoiceFunction.class,grid(p),-1000000f,cutoff,new ConstantFunction.Sampler(64f),branch);
                            var out=DensityBuffer.createUnpooled(v.size());
                            root.sampleVolume(SamplerContext.EMPTY_UNCACHED,out,v);
                            for(int i=0;i<out.size();i++) record(out.get(i));
                        }
                    }
                    finish("ridges-"+y+"-"+dx+"-"+noise.getClass().getSimpleName());
                }
            }
        } catch(Exception e) {throw new AssertionError(e);}
    }
}
