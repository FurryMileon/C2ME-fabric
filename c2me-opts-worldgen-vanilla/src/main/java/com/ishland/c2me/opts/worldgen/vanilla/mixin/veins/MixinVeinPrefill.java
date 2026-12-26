/*
 * SPDX-License-Identifier: LGPL-3.0-only
 *
 * This file is a part of Concurrent Chunk Management Engine,
 * a mod designed to improve the chunk performance of Minecraft.
 *
 * Copyright (c) 2021-2026 ishland
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation, version 3 only.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.ishland.c2me.opts.worldgen.vanilla.mixin.veins;

import com.ishland.c2me.opts.worldgen.vanilla.common.surface.OreWitness;
import com.ishland.c2me.opts.worldgen.vanilla.common.veins.VeinField;
import net.minecraft.util.math.noise.SamplingRegion;
import net.minecraft.world.gen.densityfunction.RangeChoiceDensityFunction;
import net.minecraft.world.gen.sampler.SampleBuffer;
import net.minecraft.world.gen.sampler.Sampler;
import net.minecraft.world.gen.surfacebuilder.BlockStateRule;
import net.minecraft.world.gen.surfacebuilder.MaterialRuleContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = MaterialRuleContext.DensityProvider.class, priority = 1000)
public abstract class MixinVeinPrefill implements OreWitness.Compact {
    @Shadow @Final private MaterialRuleContext field_1_10769;
    @Shadow @Final private Sampler.Contextual sampler;
    @Shadow @Final private SamplingRegion region;
    @Shadow @Final private boolean yVariant;
    @Shadow private SampleBuffer buf;
    @Unique private VeinField c2me$field;
    @Unique private boolean c2me$density, c2me$copper;

    @Inject(method = "populate", at = @At("HEAD"), cancellable = true)
    private void c2me$prepareVeins(CallbackInfo ci) {
        if (yVariant || buf != null) return;
        if (c2me$field == null) {
            c2me$field = VeinField.bind(sampler, region);
            if (c2me$field == null) return;
            if (sampler.sampler() instanceof RangeChoiceDensityFunction.VariableSampler range) {
                c2me$density = true;
                c2me$copper = range.minInclusive() == 0;
            }
        }
        ci.cancel();
    }

    @Override public OreWitness c2me$witness(BlockStateRule original) {
        return c2me$density ? c2me$field.witness(field_1_10769, original) : null;
    }

    @Inject(method = "get", at = @At("HEAD"), cancellable = true)
    private void c2me$readVein(CallbackInfoReturnable<Float> cir) {
        if (c2me$field == null) return;
        int index = region.getIndexFromBlockCoords(field_1_10769.getBlockX(), field_1_10769.getBlockY(), field_1_10769.getBlockZ());
        if (index == SamplingRegion.NOT_IN_REGION) return;
        int dy = field_1_10769.getBlockY() - region.minBlockY();
        int col = (field_1_10769.getBlockX() - region.minBlockX()) * 16 + field_1_10769.getBlockZ() - region.minBlockZ();
        cir.setReturnValue(c2me$density ? c2me$field.density(col, dy, c2me$copper) : c2me$field.richness(col, dy));
    }
}
