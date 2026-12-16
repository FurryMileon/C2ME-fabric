package gen.extra;
import java.security.MessageDigest;
import java.util.HexFormat;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.densityfunction.*;
import net.minecraft.world.level.levelgen.densityfunction.generator.*;
import net.minecraft.world.level.levelgen.synth.*;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=MinecraftServer.class,remap=false)
public abstract class FloatProof {
    @Inject(method="runServer",at=@At("HEAD"))
    private void sample(CallbackInfo ci) throws Exception {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        var r=RandomSource.create(2392879);
        var ctx=SamplerContext.builder().useBufferArena(new DensityBufferPool(0)).enableCaches().build();
        var shifts=NoiseStack.builder().add(new PerlinNoise(r),0.0625,0.7f).add(new PerlinNoise(r),0.1335,-0.33f).add(new PerlinNoise(r),1.25,1.2f).build();
        var a=new NoiseFunction.Sampler(new PerlinNoise(r),0.3,0.15);
        var b=new NoiseFunction.Sampler(new PerlinNoise(r),0.675,0.987);
        long seen=0;
        for(var v:new DensityVolume[]{new DensityVolume(5,49,5,-9,-64,-12,4,8,4),new DensityVolume(16,1,16,-168,55,1),
                new DensityVolume(16,111,16,-29999937,-65,29999917),new DensityVolume(7,3,2,200000,-20,-1,45,35,22),
                new DensityVolume(1,4,2,2345,-12,-203),new DensityVolume(3,9,6,2147483641,2147483643,-1,7,8,90),
                new DensityVolume(1,24,1,Integer.MAX_VALUE,-10,Integer.MIN_VALUE),
                new DensityVolume(2,1,7,Integer.MAX_VALUE-4,-19,Integer.MAX_VALUE-24,4,3,4)}){
            for(double scale:new double[]{-65536,0,.125,Math.nextUp(0.1),230,1.0e7}){
                for(DensitySampler input:new DensitySampler[]{a,b,new ConstantFunction.Sampler(-0f),new ConstantFunction.Sampler(Float.NaN),
                        new ConstantFunction.Sampler(Float.NEGATIVE_INFINITY),new ConstantFunction.Sampler(Float.MAX_VALUE)}) {
                    var single=NoiseStack.builder().add(new PerlinNoise(r),0.025,0.567f).build();
                    for(DensitySampler s:new DensitySampler[]{new NoiseFunction.ShiftedXzSampler(input,b,single,scale,scale*0.125),
                            new NoiseFunction.ShiftedXzSampler(input,b,shifts,scale,scale*0.125),
                            new NoiseFunction.ShiftedXyzSampler(a,input,b,shifts,scale,scale*0.325)}) {
                        var out=DensityBuffer.createUnpooled(v.size());
                        out.fill(42.0f);
                        s.sampleVolume(ctx,out,v);
                        for(int i=0;i<v.size();i++){
                            int bits=Float.floatToIntBits(out.get(i));
                            for(int j=0;j<4;j++)sha.update((byte)(bits >>> (j*8)));
                        }
                        seen+=v.size();
                    }
                }
            }
        }
        System.out.println("FLOAT_PROOF shift "+seen+" "+HexFormat.of().formatHex(sha.digest()));
        var offset=GradientNoise.class.getDeclaredField("offsetY");offset.setAccessible(true);
        int hits=0;
        for(int seed=1;seed<=200;seed++){
            var p=new SmearedPerlinNoise(RandomSource.create(seed),1.0);
            double y=offset.getDouble(p)-1;
            double f=y-Math.floor(y);
            double smear=f/(1-(1e-7+1e-7f)*.5);
            if ((int)(f/smear+1e-7)==(int)(f/smear+1e-7f)) continue;
            hits++;
            var n=new SmearedPerlinNoise(RandomSource.create(seed),smear);
            var v=new DensityVolume(3,32,3,4,-1,-7);
            var out=DensityBuffer.createUnpooled(v.size());
            n.addToVolume(out,v,0.6,1,1);
            for(int i=0;i<v.size();i++){
                int bits=Float.floatToRawIntBits(out.get(i));
                for(int j=0;j<4;j++)sha.update((byte)(bits >>> (j*8)));
            }
        }
        if(hits<1)throw new AssertionError("no rounding boundaries");
        System.out.println("FLOAT_PROOF smear "+(hits*288)+" "+HexFormat.of().formatHex(sha.digest()));
        ctx.clearCaches();
    }
}
