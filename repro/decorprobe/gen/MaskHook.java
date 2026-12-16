package gen.decorprobe.mixin;

import gen.decorprobe.DecorProbe;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.BiomeFilter;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BiomeFilter.class)
abstract class MaskHook {
    @Inject(method="shouldPlace",at=@At("RETURN"))
    private void decorprobe$filter(PlacementContext context, RandomSource random, BlockPos pos, CallbackInfoReturnable<Boolean> ci) {
        DecorProbe.observeFilter(context,pos,ci.getReturnValueZ());
    }
}
