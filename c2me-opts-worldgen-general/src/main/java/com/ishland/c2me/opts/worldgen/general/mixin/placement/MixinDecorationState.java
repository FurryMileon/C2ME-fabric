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

package com.ishland.c2me.opts.worldgen.general.mixin.placement;

import com.ishland.c2me.opts.worldgen.general.common.placement.SimplePlacement;
import net.minecraft.world.gen.feature.FeaturePlacer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

// Keep the interface separate so OverwrittenTargets can omit the entire placement injector.
@Mixin(value = FeaturePlacer.class, priority = 1000)
public abstract class MixinDecorationState implements SimplePlacement.Owner {
    @Unique private SimplePlacement c2me$decoration;

    @Override public SimplePlacement c2me$getDecoration() {
        return c2me$decoration;
    }

    @Override public void c2me$setDecoration(SimplePlacement decoration) {
        c2me$decoration = decoration;
    }
}
