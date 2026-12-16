package gen.active;
import gen.cover.Coverage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets="com.ishland.c2me.opts.worldgen.vanilla.common.structure_weight_sampler.StructureSupport",remap=false)
abstract class Regions {
    @Inject(method="fill",at=@At("RETURN"))
    private static void count(net.minecraft.world.level.levelgen.densityfunction.DensityBuffer out,
                              net.minecraft.world.level.levelgen.densityfunction.DensityVolume v,
                              net.minecraft.world.level.levelgen.structure.BoundingBox box,
                              java.util.List<?> pieces, java.util.List<?> junctions, CallbackInfoReturnable<Boolean> result) {
        Coverage.describe(out, v, box, pieces, junctions);
        if(result.getReturnValueZ()) Coverage.support.increment(); else Coverage.fallback.increment();
    }
}
