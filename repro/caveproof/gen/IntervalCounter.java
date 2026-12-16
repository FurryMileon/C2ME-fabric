package gen.cave;

import gen.measure.Demand;
import net.minecraft.world.level.levelgen.densityfunction.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="net.minecraft.world.level.levelgen.densityfunction.op.IntervalSelectFunction$Sampler",remap=false,priority=2000)
abstract class IntervalCounter {
    @Inject(method="sampleVolume",at=@At("HEAD"))
    private void caveproof$count(SamplerContext ctx,DensityBuffer out,DensityVolume volume,CallbackInfo ci){
        if (Thread.currentThread()==Demand.driver) {
            Demand.samples+=volume.size();
            Demand.calls++;
        }
    }
}
