// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.veins.mixin;

import com.ishland.c2me.opts.worldgen.kernels.surface.OreWitness;
import com.ishland.c2me.opts.worldgen.kernels.veins.VeinField;
import com.ishland.c2me.opts.worldgen.kernels.veins.VeinPattern;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.world.level.levelgen.material.MaterialRuleContext$PrefillableDensityGetter", remap = false)
public abstract class MixinVeinPrefill implements OreWitness.Compact {
    @Shadow @Final private MaterialRuleContext this$0;
    @Shadow @Final private DensitySampler.Bound sampler;
    @Shadow @Final private DensityVolume prefillVolume;
    @Shadow @Final private boolean is2d;
    @Shadow private DensityBuffer prefillBuffer;
    @Unique private VeinField c2me$field;
    @Unique private boolean c2me$density, c2me$copper;

    @Inject(method = "prefillIfNeeded", at = @At("HEAD"), cancellable = true)
    private void c2me$prepareVeins(CallbackInfo ci) {
        if (is2d || prefillBuffer != null) return;
        if (c2me$field == null) {
            c2me$field = VeinField.bind(sampler, prefillVolume);
            if (c2me$field == null) return;
            if (sampler.sampler() instanceof VeinPattern.Range range) {
                c2me$density = true;
                c2me$copper = range.minInclusive() == 0;
            }
        }
        ci.cancel();
    }

    @Override public OreWitness c2me$witness(RuleEvaluator original) {
        return c2me$density ? c2me$field.witness(this$0, original) : null;
    }

    @Inject(method = "get", at = @At("HEAD"), cancellable = true)
    private void c2me$readVein(CallbackInfoReturnable<Float> cir) {
        if (c2me$field == null) return;
        int index = prefillVolume.indexOfBlock(this$0.blockX(), this$0.blockY(), this$0.blockZ());
        if (index == DensityVolume.NO_BLOCK) return;
        int dy = this$0.blockY() - prefillVolume.minBlockY();
        int col = (this$0.blockX() - prefillVolume.minBlockX()) * 16 + this$0.blockZ() - prefillVolume.minBlockZ();
        cir.setReturnValue(c2me$density ? c2me$field.density(col, dy, c2me$copper) : c2me$field.richness(col, dy));
    }
}
