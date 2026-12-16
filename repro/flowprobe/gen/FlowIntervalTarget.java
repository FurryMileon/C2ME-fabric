package gen.flowprobe.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "gen.Generate", remap = false)
abstract class FlowIntervalTarget {
}
