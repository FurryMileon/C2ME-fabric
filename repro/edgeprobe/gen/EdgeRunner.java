package gen.edgehook;

import gen.sculkutil.LichenCases;
import gen.sculkutil.RoomCases;
import gen.sculkutil.VerticalCases;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
abstract class EdgeRunner {
    @Unique private boolean edge$ran;

    @Inject(method="tickChildren", at=@At("RETURN"))
    private void edge$exercise(BooleanSupplier running, CallbackInfo ci) throws Exception {
        if (edge$ran) return;
        edge$ran=true;
        var level=((MinecraftServer)(Object)this).overworld();
        boolean pack="1".equals(System.getenv("V7_AIR"));
        if (Blocks.STONE.defaultBlockState().is(BlockTags.AIR)!=pack) throw new AssertionError("wrong #air data");
        VerticalCases.run(level);
        if (!pack) {
            RoomCases.run(level);
            LichenCases.run(level);
        }
        System.out.println("EDGE_OK custom_air="+pack);
    }
}
