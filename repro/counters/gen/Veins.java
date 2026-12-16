package gen.active;
import gen.cover.Coverage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="com.ishland.c2me.opts.worldgen.vanilla.common.veins.VeinField",remap=false)
abstract class Veins {
    @Shadow @Final private long[] candidates;
    @Shadow @Final private float[] knots;
    @Inject(method="<init>",at=@At("RETURN"))
    private void count(CallbackInfo ci) {
        Coverage.grid.increment();
        if(candidates.length==0)Coverage.empty.increment();
        Coverage.bytes.add(knots.length*4L+candidates.length*8L);
        for(long word:candidates)Coverage.bits.add(Long.bitCount(word));
    }
    @Inject(method="materialize",at=@At("RETURN"))
    private void replay(CallbackInfo ci){ Coverage.reload.increment(); }
}
