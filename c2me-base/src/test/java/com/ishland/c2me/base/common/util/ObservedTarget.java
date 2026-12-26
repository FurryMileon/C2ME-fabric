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

package com.ishland.c2me.base.common.util;

/** Each method is changed in one way by the test mixins, or is not supposed to be. */
public class ObservedTarget extends ObservedParent implements ObservedLight {
    private int field;

    public int overwritten() {
        return 1;
    }

    public int replaced() {
        return 1;
    }

    public void injected() {
    }

    public void injected(int overload) {
    }

    public void bare() {
    }

    public void wildOne() {
    }

    public void wildTwo() {
    }

    public void wrapped() {
    }

    public void wrappedTwice() {
    }

    public void wrappedAndInjected() {
    }

    public void wrappedAroundHelper() {
    }

    public int returned() {
        return 1;
    }

    public int calls() {
        return Math.abs(this.field);
    }

    public void withLambda() {
        Runnable task = () -> this.field++;
        task.run();
    }

    public int untouched() {
        return this.field;
    }

    public int callsUntouched() {
        return untouched();
    }
}
