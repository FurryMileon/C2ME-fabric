// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels;

import com.ishland.c2me.base.common.ModuleMixinPlugin;
import com.ishland.c2me.opts.worldgen.vanilla.common.Config;

/** Replacing C2ME's structure sampler must not bypass its opt-out or compatibility rules. */
public final class KernelPlugin extends ModuleMixinPlugin {
    @Override
    public void onLoad(String mixinPackage) {
        super.onLoad("com.ishland.c2me.opts.worldgen.vanilla.mixin");
    }

    @Override
    public boolean shouldApplyMixin(String target, String mixin) {
        return super.shouldApplyMixin(target, mixin) && Config.optimizeStructureWeightSampler;
    }
}
