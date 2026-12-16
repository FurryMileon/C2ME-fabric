package gen.decorprobe.mixin;

import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.placement.FeaturePlacer;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = {ChunkStatusTasks.class, ChunkGenerator.class, FeaturePlacer.class, WorldgenRandom.class, WorldGenRegion.class, OreFeature.class}, remap = false)
abstract class DecorTargets {
}
