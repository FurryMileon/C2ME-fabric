package gen.flowprobe.mixin;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "com.ishland.flowsched.scheduler.ItemHolder", remap = false)
abstract class FlowHolderTarget {
}
