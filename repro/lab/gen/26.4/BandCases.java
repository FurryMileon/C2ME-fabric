package gen;

import java.security.MessageDigest;
import java.util.HexFormat;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.densityfunction.*;
import net.minecraft.world.level.levelgen.densityfunction.generator.*;
import net.minecraft.world.level.levelgen.densityfunction.op.*;
import net.minecraft.world.level.levelgen.synth.*;
import static net.minecraft.world.level.levelgen.densityfunction.op.BinaryFunction.*;
import static net.minecraft.world.level.levelgen.densityfunction.op.UnaryFunction.*;

public final class BandCases implements DedicatedServerModInitializer {
    private final MessageDigest sha;
    private int seen;
    private final RandomSource gen=RandomSource.create(-199000813);
    public BandCases() throws Exception {sha=MessageDigest.getInstance("SHA-256");}
    private static DensitySampler create(Class<?> name, String sub, Object... args) throws Exception {
        var ctor=Class.forName(name.getName()+"$"+sub).getDeclaredConstructors()[0];ctor.setAccessible(true);
        return (DensitySampler)ctor.newInstance(args);
    }
    private NoiseStack noise(double frequency){
        return NoiseStack.builder().add(new PerlinNoise(gen),frequency,.8f).add(new PerlinNoise(gen),frequency*1.0181268882175227,.45f).build();
    }
    private void test(DensitySampler sampler, SamplerContext c, DensityVolume v) {
        var out=DensityBuffer.createUnpooled(v.size()+9);out.fill(Float.NEGATIVE_INFINITY);
        sampler.sampleVolume(c,out.slice(v.size()),v);
        for(int i=0;i<v.size();i++){
            int bits=Float.floatToRawIntBits(out.get(i));
            for(int j=0;j<4;j++)sha.update((byte)(bits>>>(j*8)));
            seen++;
        }
        for(int i=v.size();i<out.size();i++)if(out.get(i)!=Float.NEGATIVE_INFINITY)throw new AssertionError("out of bounds");
    }
    private void paired() throws Exception {
        NoiseStack a=noise(.01001), b=noise(.01002);
        DensitySampler[] left=new DensitySampler[4],right=new DensitySampler[4];
        double[] scales={4.0/3,1,2.0/3,.5};
        for(int i=0;i<4;i++){
            double s=scales[i];
            left[i]=new ConstMulSampler(new NoiseFunction.Sampler(a,s,s),(float)(1.0/s));
            right[i]=new ConstMulSampler(new NoiseFunction.Sampler(b,s,s),(float)(1.0/s));
        }
        for(double freq:new double[]{0,.00048828125,.1,3,Double.NaN}){
            var control=new CachingDensitySampler(3,new NoiseFunction.Sampler(noise(freq),2,1));
            var x=create(IntervalSelectFunction.class,"Sampler",control,new float[]{-.5f,0,.5f},left);
            var y=create(IntervalSelectFunction.class,"Sampler",control,new float[]{-.5f,0,.5f},right);
            var max=new MaxSampler(new AbsSampler(x),new AbsSampler(y),2);
            var ctx=SamplerContext.builder().enableCaches().useBufferArena(new DensityBufferPool(4)).build();
            for(int h:new int[]{7,8,16,49,63,64,65}) for(int i=0;i<11;i++) {
                var v=new DensityVolume(5,h,5,12345*i-57109,-64,7-i*9391,4,8,4);
                test(max,ctx,v);
                test(control,ctx,v);
                test(max,SamplerContext.EMPTY_UNCACHED,v);
            }
            ctx.clearCaches();
        }
        System.out.println("BANDPROOF twins "+seen+" "+HexFormat.of().formatHex(sha.digest()));seen=0;
    }
    private void blended() throws Exception {
        var lo=new NoiseFunction.Sampler(BlendedNoise.createFbm(gen,-15,684.412,0.9999847412109375),171.103,85.5515);
        var hi=new NoiseFunction.Sampler(BlendedNoise.createFbm(gen,-15,684.412,0.9999847412109375),171.103,85.5515);
        var real=new BlendedNoise(0.25,0.125,80,160,8).compileSampler(gen);
        var ctx=SamplerContext.builder().enableCaches().useBufferArena(new DensityBufferPool(4)).build();
        for(int h:new int[]{1,8,49,63,64,65}){
            var v=new DensityVolume(5,h,5,-29999957,-64,29999963,4,8,4);
            test(real,ctx,v);
            for(float a:new float[]{-0f,0f,Float.MIN_VALUE,.5f,Math.nextDown(1f),1f,Float.NaN}){
                var weight=new ClampFunction.Sampler(new ConstantFunction.Sampler(a),0,1);
                test(new LerpFunction.Sampler(weight,lo,hi),ctx,v);
                test(new LerpFunction.Sampler(weight,hi,lo),ctx,v);
            }
            var line=create(GradientFunction.class,"ClampedSampler",Direction.Axis.Y,-32,-32,64,0f,1/96f);
            test(new LerpFunction.Sampler(new ClampFunction.Sampler(line,0,1),lo,hi),ctx,v);
            test(real,SamplerContext.EMPTY_UNCACHED,new DensityVolume(8,h,8,-256,-119,404,8,8,4));
            test(real,SamplerContext.EMPTY_UNCACHED,new DensityVolume(9,h,8,512,64,-148,4,1,4));
        }
        ctx.clearCaches();
        System.out.println("BANDPROOF blend "+seen+" "+HexFormat.of().formatHex(sha.digest()));seen=0;
    }
    @Override public void onInitializeServer(){
        try{
            NoiseStack branchNoise=noise(.0078125);
            DensitySampler modulator=new NoiseFunction.Sampler(noise(.00048828125),2,1);
            float[] thresholds={-.75f,-.5f,.5f,.75f};
            float[] amplitudes={.5f,.75f,1,2,3};
            DensitySampler[] alternatives=new DensitySampler[5];
            for(int i=0;i<5;i++)alternatives[i]=new ConstMulSampler(new NoiseFunction.Sampler(branchNoise,1.0/amplitudes[i],1.0/amplitudes[i]),amplitudes[i]);
            var width=new CachingDensitySampler(0,new ConstAddSampler(new ConstMulSampler(new NoiseFunction.Sampler(noise(.00048828125),2,1),-.34999996f),-.95f));
            var elevation=new SliceFunction.YSampler(new CachingDensitySampler(1,new ConstMulSampler(new NoiseFunction.Sampler(noise(.00390625),1,0),8)),0);
            var gradient=new SliceFunction.XzSampler(create(GradientFunction.class,"ClampedSampler",Direction.Axis.Y,-64,-64,320,8f,-.125f),0,0);
            var rhs=new CubeSampler(new AddSampler(new AbsSampler(new AddSampler(elevation,gradient)),width));
            for(int mode=0;mode<9;mode++){
                DensitySampler gate=mode==0?modulator:mode==1?new CachingDensitySampler(4,modulator):new ConstantFunction.Sampler(switch(mode){
                    case 2->-.75f;case 3->-.5f;case 4->.5f;case 5->.75f;case 6->Float.NaN;case 7->Float.NEGATIVE_INFINITY;default->Math.nextDown(.75f);});
                var select=create(IntervalSelectFunction.class,"Sampler",gate,thresholds,alternatives);
                var lhs=new AddSampler(new AbsSampler(select),new ConstMulSampler(width,.083f));
                var max=new MaxSampler(lhs,rhs,2000f);
                var clamp=new ClampFunction.Sampler(max,-1,1);
                var capped=new ConstMinSampler(max,1);
                for(boolean caching:new boolean[]{false,true}){
                    var ctx=caching ? SamplerContext.builder().enableCaches().useBufferArena(new DensityBufferPool(4)).build() : SamplerContext.EMPTY_UNCACHED;
                    for(var v:new DensityVolume[]{new DensityVolume(5,49,5,1024,-64,-11728,4,8,4),
                            new DensityVolume(5,49,5,-29999999,-64,29999931,4,8,4),new DensityVolume(5,49,5,-8,-64,-8,4,8,4),
                            new DensityVolume(5,31,5,-80,160,80,4,8,4),new DensityVolume(1,1,1,-3,0,-1,1,1,1),
                            new DensityVolume(8,128,9,-550,0,650,2,1,2),new DensityVolume(4,17,5,10,-9,15,2,1,2),
                            new DensityVolume(9,55,3,180,-72,-500,3,3,5),new DensityVolume(4,23,9,111,24,-119,5,7,8)}){
                        test(clamp,ctx,v);test(capped,ctx,v);test(select,ctx,v);test(width,ctx,v);
                    }
                    ctx.clearCaches();
                }
                System.out.println("BANDPROOF "+mode+" "+seen+" "+HexFormat.of().formatHex(sha.digest()));seen=0;
            }
            paired();
            blended();
        }catch(Exception ex){throw new AssertionError(ex);}
    }
}
