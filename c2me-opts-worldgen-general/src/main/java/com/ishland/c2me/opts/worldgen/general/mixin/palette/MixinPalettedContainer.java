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

package com.ishland.c2me.opts.worldgen.general.mixin.palette;

import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.common.region.PaletteGrowth;
import com.ishland.c2me.opts.worldgen.general.common.region.PalettePacking;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.util.collection.PaletteStorage;
import net.minecraft.util.thread.LockHelper;
import net.minecraft.world.chunk.PaletteProvider;
import net.minecraft.world.chunk.ReadableContainer;
import net.minecraft.world.chunk.ArrayPalette;
import net.minecraft.world.chunk.BiMapPalette;
import net.minecraft.world.chunk.Palette;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.SingularPalette;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.Arrays;
import java.util.Optional;

/** Keep each common palette on a separate type profile; leave the volatile data snapshot intact. */
@Mixin(value = PalettedContainer.class, priority = 1000)
public abstract class MixinPalettedContainer {
    @Shadow @Final private LockHelper lockHelper;
    @Unique private static final VarHandle C2ME$PERMIT;
    @Unique private static final LockHelper C2ME$COMPACT;
    @Unique private LockHelper c2me$permit;

    static {
        try {
            C2ME$PERMIT = MethodHandles.lookup().findVarHandle(PalettedContainer.class, "c2me$permit", LockHelper.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
        // Don't share a marker if a mixin or an access widener could observe or use the real field.
        C2ME$COMPACT = WorldgenMixins.privateStorage(PalettedContainer.class, LockHelper.class)
                && WorldgenMixins.unmodifiedIncludingAdditions(LockHelper.class)
                ? new LockHelper("PalettedContainer") : null;
    }

    @WrapOperation(method = "<init>*", at = @At(value = "NEW", target = "net/minecraft/util/thread/LockHelper"),
            require = 0, expect = 0)
    private LockHelper c2me$detector(String name, Operation<LockHelper> original) {
        return C2ME$COMPACT != null && ((Object) this).getClass() == PalettedContainer.class && "PalettedContainer".equals(name)
                ? C2ME$COMPACT : original.call(name);
    }

    @WrapMethod(method = "lock")
    private void c2me$acquire(Operation<Void> original) {
        if (C2ME$COMPACT == null || this.lockHelper != C2ME$COMPACT) {
            original.call();
            return;
        }
        LockHelper detector = c2me$transition(null, C2ME$COMPACT);
        if (detector != null) detector.lock();
    }

    @WrapMethod(method = "unlock")
    private void c2me$release(Operation<Void> original) {
        if (C2ME$COMPACT == null || this.lockHelper != C2ME$COMPACT) {
            original.call();
            return;
        }
        LockHelper detector = c2me$transition(C2ME$COMPACT, null);
        if (detector != null) detector.unlock();
    }

    // A semaphore with one permit until a conflicting acquisition or extra release.
    // null = available, COMPACT = taken, otherwise permanently delegate to vanilla.
    // The exchanges provide the release/acquire edge. Install a detector with the same permit
    // count before delegating, retrying if another operation changed the state first. A permit
    // isn't thread-owned, so the contender can take it on behalf of the current holder.
    @Unique
    private LockHelper c2me$transition(LockHelper from, LockHelper to) {
        while (true) {
            LockHelper observed = (LockHelper) C2ME$PERMIT.compareAndExchange(this, from, to);
            if (observed == from) return null;
            if (observed != to) return observed;
            LockHelper detector = new LockHelper("PalettedContainer");
            if (observed == C2ME$COMPACT) detector.lock();
            if (C2ME$PERMIT.compareAndSet(this, observed, detector)) return detector;
        }
    }

    @Redirect(method = {"get(I)Ljava/lang/Object;", "swap(ILjava/lang/Object;)Ljava/lang/Object;"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/chunk/Palette;get(I)Ljava/lang/Object;"),
            require = 0, expect = 0)
    private Object c2me$readPalette(Palette<?> palette, int index) {
        if (palette instanceof ArrayPalette<?> linear) return linear.get(index);
        if (palette instanceof SingularPalette<?> single) return single.get(index);
        if (palette instanceof BiMapPalette<?> hashed) return hashed.get(index);
        return palette.get(index);
    }

    @WrapWithCondition(method = "onResize", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/chunk/PalettedContainer$Data;importFrom(Lnet/minecraft/world/chunk/Palette;Lnet/minecraft/util/collection/PaletteStorage;)V"),
            require = 0, expect = 0, allow = 1)
    private <T> boolean c2me$growPalette(PalettedContainer.Data<T> destination, Palette<T> source, PaletteStorage storage) {
        return ((Object) this).getClass() != PalettedContainer.class || !PaletteGrowth.copy(destination, source, storage);
    }

    @SuppressWarnings("unchecked")
    @WrapMethod(method = "serialize", require = 0, expect = 0)
    private <T> ReadableContainer.Serialized<T> c2me$serialize(PaletteProvider<T> provider,
                                                            Operation<ReadableContainer.Serialized<T>> original) {
        PalettePacking.DiskPalette<T> packed = PalettePacking.pack((PalettedContainer<T>) (Object) this, provider);
        if (packed == null) return original.call(provider);
        return new ReadableContainer.Serialized<>(packed.entries(), Optional.ofNullable(packed.words()).map(Arrays::stream),
                packed.bits());
    }
}
