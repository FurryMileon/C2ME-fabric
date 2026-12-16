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

package com.ishland.c2me.opts.allocs.common.ore;

import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

import java.util.Arrays;

public final class OreScratch {
    public static final int MAX_SIZE = 64;
    // 2 * (ceil(MAX_SIZE / 8) + ceil(MAX_SIZE / 16 + 0.5)).
    public static final int MAX_GRID = 26;
    private static final ThreadLocal<Slot> POOL = ThreadLocal.withInitial(Slot::new);

    private final Slot owner;
    private double[] spheres;
    private int[] minY;
    private int[] maxY;

    private OreScratch(Slot owner) {
        this.owner = owner;
    }

    public static boolean ownsGeometryLocals(Class<?> type, String ownMixin) {
        try {
            for (var method : type.getDeclaredMethods()) {
                var origin = method.getDeclaredAnnotation(MixinMerged.class);
                if (origin != null && !origin.mixin().equals(ownMixin)
                        && !method.isAnnotationPresent(Invoker.class) && !method.isAnnotationPresent(Accessor.class)) {
                    return false;
                }
            }
            return true;
        } catch (LinkageError | TypeNotPresentException unavailable) {
            return false;
        }
    }

    public static OreScratch borrow(int sphereWords) {
        Slot owner = POOL.get();
        OreScratch scratch = owner.free;
        // A nested call cannot borrow this scratch, even if an RNG or world callback reenters.
        owner.free = null;
        if (scratch == null) scratch = new OreScratch(owner);
        if (scratch.spheres == null || scratch.spheres.length < sphereWords) {
            scratch.spheres = new double[sphereWords];
        }
        return scratch;
    }

    public double[] spheres() {
        return spheres;
    }

    public int[] minY(int width) {
        int cells = width * width;
        if (maxY == null || maxY.length < cells) {
            minY = new int[cells + width + 1];
            maxY = new int[cells];
        } else {
            // Old spans are initialized on first touch. Only the row masks and X mask must start clear.
            Arrays.fill(minY, maxY.length, minY.length, 0);
        }
        return minY;
    }

    public int[] maxY() {
        return maxY;
    }

    public void release() {
        // Only normal returns recycle. A throw abandons private scratch, never a stuck lease.
        owner.free = this;
    }

    private static final class Slot {
        private OreScratch free;
    }
}
