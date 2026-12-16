package gen.cave;

import gen.measure.Demand;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets="com.ishland.c2me.opts.worldgen.kernels.lattice.PerlinLattice", remap=false)
abstract class LatticeCounter {
    @Shadow @Final private long[] live;

    @Inject(method="addVisible",at=@At("RETURN"))
    private void caveproof$countOctaves(short[] pairs, DensityBuffer dst, int sx, int sy, int sz, float amplitude,
                                       CallbackInfoReturnable<Boolean> ci) {
        if (Thread.currentThread()!=Demand.blendDriver) return;
        Demand.denseSamples+=(long)sx*sy*sz;
        if (!ci.getReturnValueZ()) return;
        Demand.maskedSamples+=(long)sx*sy*sz;
        for(int i=0;i<sx*sz;i++) Demand.skipped+=sy-Long.bitCount(live[i]);
    }
}
