// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.columns.mixin;

import com.ishland.c2me.opts.worldgen.kernels.columns.ColumnGradient;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.generator.ConstantFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.SliceFunction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="net.minecraft.world.level.levelgen.densityfunction.op.RangeChoiceFunction$Sampler", remap=false)
public abstract class MixinColumnRange {
    @Shadow @Final private DensitySampler input;
    @Shadow @Final private DensitySampler whenInRange;
    @Shadow @Final private DensitySampler whenOutOfRange;
    @Shadow @Final private float minInclusive;
    @Shadow @Final private float maxExclusive;

    @Inject(method="sampleVolume", at=@At("HEAD"), cancellable=true)
    private void c2me$selectColumnRange(SamplerContext context, DensityBuffer output, DensityVolume volume, CallbackInfo ci) {
        var predicate = input instanceof SliceFunction.XzSampler slice ? slice.input() : input;
        if (!(predicate instanceof ColumnGradient gradient) || gradient.axis() != Direction.Axis.Y) return;
        boolean constantInside = whenInRange instanceof ConstantFunction.Sampler;
        if (!((constantInside ? whenInRange : whenOutOfRange) instanceof ConstantFunction.Sampler constant)
                || !ColumnGradient.contiguous(volume, output)) return;

        int start = -1, end = 0, height = volume.sizeY();
        for (int y = 0; y < height; ++y) {
            float value = gradient.compute(volume.blockY(y));
            if (value >= minInclusive && value < maxExclusive) {
                if (start < 0) start = y;
                else if (end != y) return;
                end = y + 1;
            }
        }
        if (start == -1 || (start == 0 && end == height)) {
            (start == -1 ? whenOutOfRange : whenInRange).sampleVolume(context, output, volume);
        } else {
            // Never crop the variable sampler. Its cache key and interpolation grid span the whole input volume.
            DensitySampler variable = constantInside ? whenOutOfRange : whenInRange;
            if (!variable.getClass().getName().startsWith("net.minecraft.world.level.levelgen.densityfunction.")) return;
            variable.sampleVolume(context, output, volume);
            float fill = constant.value();
            for (int base = 0, size = volume.size(); base < size; base += height) {
                if (constantInside) output.setRange(base + start, end - start, fill);
                else {
                    output.setRange(base, start, fill);
                    output.setRange(base + end, height - end, fill);
                }
            }
        }
        ci.cancel();
    }
}
