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

package com.ishland.c2me.base.testmixin;

import com.ishland.c2me.base.common.util.ObservedTarget;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.IntSupplier;

@Mixin(ObservedTarget.class)
public abstract class ForeignChanges {
    @Unique
    private final IntSupplier foreign$supplier = () -> 1;

    @Overwrite
    public int overwritten() {
        return 2;
    }

    public int replaced() {
        return 2;
    }

    public int light() {
        return 15;
    }

    @Unique
    public int foreign$added() {
        return this.foreign$supplier.getAsInt();
    }

    @Inject(method = "injected()V", at = @At("HEAD"))
    private void foreign$exact(CallbackInfo ci) {
    }

    // A handler whose name looks like that of a lambda.
    @Inject(method = "bare", at = @At("HEAD"))
    private void foreign$lambda$bare(CallbackInfo ci) {
    }

    @Inject(method = "/^wild/", at = @At("HEAD"))
    private void foreign$wildcard(CallbackInfo ci) {
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void foreign$constructor(CallbackInfo ci) {
    }

    @Inject(method = "lambda$withLambda$0", at = @At("HEAD"))
    private void foreign$lambda(CallbackInfo ci) {
    }

    @Inject(method = "missing", at = @At("HEAD"), require = 0)
    private void foreign$optional(CallbackInfo ci) {
    }

    @WrapMethod(method = "wrapped")
    private void foreign$wrapMethod(Operation<Void> original) {
        original.call();
    }

    @WrapMethod(method = {"wrappedTwice", "wrappedAndInjected"})
    private void foreign$wrapForAnother(Operation<Void> original) {
        original.call();
    }

    @WrapMethod(method = "wrappedAroundHelper")
    private void foreign$wrapWithHelper(Operation<Void> original) {
        foreign$helper();
        original.call();
    }

    @Unique
    private void foreign$helper() {
    }

    @ModifyReturnValue(method = "returned", at = @At("RETURN"))
    private int foreign$returnValue(int original) {
        return original;
    }

    @WrapOperation(method = "calls", at = @At(value = "INVOKE", target = "Ljava/lang/Math;abs(I)I"))
    private int foreign$wrapOperation(int value, Operation<Integer> original) {
        return original.call(value);
    }
}
