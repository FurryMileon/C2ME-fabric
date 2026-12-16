// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.fiddle.mixin;

import com.ishland.c2me.opts.worldgen.kernels.fiddle.CachedBiomeFiddle;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.CachedChunkBiomeResolver;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CachedChunkBiomeResolver.class, remap = false)
public abstract class MixinCachedChunkBiomeResolver {

    @Shadow @Final private Holder<Biome>[] noiseBiomes;
    @Shadow @Final private double[] fiddle;
    @Shadow @Final private int ySize;
    @Shadow @Final private int minQuartX;
    @Shadow @Final private int minQuartY;
    @Shadow @Final private int minQuartZ;

    @Unique private volatile long c2me$fiddleGeneration;

    @Inject(method = "fill", at = @At("HEAD"), require = 1)
    private void c2me$noteFiddleRefill(NoiseBiomeResolver source, long seed, CallbackInfo ci) {
        ++this.c2me$fiddleGeneration;
    }

    @Inject(method = "fillWithQuery", at = @At("HEAD"), cancellable = true, require = 1)
    private void c2me$fillFiddledColumns(PalettedContainer<Holder<Biome>> palette,
                                       int blockX, int blockY, int blockZ,
                                       int xStart, int yStart, int zStart, int xEnd, int zEnd, int yEnd,
                                       CallbackInfo ci) {
        final CachedChunkBiomeResolver resolver = (CachedChunkBiomeResolver) (Object) this;
        // Preserve virtual getBiome dispatch on extension resolvers.
        if (resolver.getClass() != CachedChunkBiomeResolver.class) {
            return;
        }

        final int height = yEnd - yStart + 1;
        if (height != 2 && height != 4) {
            return;
        }
        final int x = blockX + xStart - 2;
        final int y = blockY + yStart - 2;
        final int z = blockZ + zStart - 2;
        if ((x >> 2) != ((blockX + xEnd - 2) >> 2)
                || (y >> 2) != ((blockY + yEnd - 2) >> 2)
                || (z >> 2) != ((blockZ + zEnd - 2) >> 2)) {
            return;
        }

        final int quartX = (x >> 2) - this.minQuartX;
        final int quartY = (y >> 2) - this.minQuartY;
        final int quartZ = (z >> 2) - this.minQuartZ;
        final int ySize = this.ySize;
        if (quartX < 0 || quartX >= 5 || quartY < 0 || quartY >= ySize - 1 || quartZ < 0 || quartZ >= 5) {
            return;
        }
        final int base = (quartX * 6 + quartZ) * ySize + quartY;
        final int xStride = ySize * 6;
        final double dy = (y & 3) * 0.25;
        for (int localX = xStart; localX <= xEnd; ++localX) {
            final double dx = ((blockX + localX - 2) & 3) * 0.25;
            for (int localZ = zStart; localZ <= zEnd; ++localZ) {
                final double dz = ((blockZ + localZ - 2) & 3) * 0.25;
                final long generation = this.c2me$fiddleGeneration;
                int corners = CachedBiomeFiddle.nearestColumn(this.fiddle, base, ySize, dx, dy, dz, height == 4);
                for (int localY = yStart; localY <= yEnd; ++localY) {
                    final Holder<Biome> biome;
                    // A palette callback can reenter fill; never reuse computed winners after that.
                    if (generation == this.c2me$fiddleGeneration) {
                        final int corner = corners & 7;
                        biome = this.noiseBiomes[base + (corner >> 2) * xStride
                                + ((corner >> 1) & 1) + (corner & 1) * ySize];
                    } else {
                        biome = resolver.getBiome(blockX + localX, blockY + localY, blockZ + localZ);
                    }
                    palette.setUnchecked(localX, localY, localZ, biome);
                    corners >>>= 3;
                }
            }
        }
        ci.cancel();
    }
}
