package gen.orehook;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = OreFeature.class, remap = false)
public interface OreFeatureInvoker {
    @Invoker("doPlace")
    boolean oreprobe$invokeDoPlace(WorldGenLevel level, RandomSource rng, double x0, double x1, double z0, double z1,
                                   double y0, double y1, int xStart, int zStart, int width);
}
