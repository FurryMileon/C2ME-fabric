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

import com.ishland.c2me.opts.worldgen.vanilla.common.veins.VeinField;
import net.minecraft.util.context.ContextParameterMap;
import net.minecraft.world.gen.sampler.SampleBufferProvider;
import net.minecraft.world.gen.sampler.SamplingContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SamplingContext.class, priority = 1000)
public abstract class MixinVeinCache implements VeinField.Owner {
    @Unique private boolean c2me$cached;
    @Unique private VeinField c2me$pending;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void c2me$noteOwnership(ContextParameterMap fields, SampleBufferProvider arena, boolean cached, CallbackInfo ci) {
        c2me$cached = cached;
    }

    @Override public boolean c2me$canDefer() { return c2me$cached; }
    @Override public VeinField c2me$veins() { return c2me$pending; }
    @Override public void c2me$defer(VeinField field) { c2me$pending = field; }

    @Inject(method = "getOrCreateCacheEntry", at = @At("HEAD"))
    private void c2me$restoreGrid(int id, CallbackInfoReturnable<?> cir) {
        VeinField field = c2me$pending;
        if (field != null && field.uses(id)) {
            // Detach before calling the normal volume path, which reenters getCacheCell.
            c2me$pending = null;
            field.materialize((SamplingContext) (Object) this);
        }
    }

    @Inject(method = "clearCaches", at = @At("HEAD"))
    private void c2me$releaseGrid(CallbackInfo ci) { c2me$pending = null; }
}
