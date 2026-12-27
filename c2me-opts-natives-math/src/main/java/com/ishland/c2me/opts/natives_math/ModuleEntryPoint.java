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

package com.ishland.c2me.opts.natives_math;

import com.ishland.c2me.base.common.config.ConfigSystem;

public class ModuleEntryPoint {

    public static final boolean allowAVX512 = new ConfigSystem.ConfigAccessor()
            .key("vanillaWorldGenOptimizations.nativeAcceleration.allowAVX512")
            .comment("""
                    Allow AVX-512 on supported CPUs. Set to false to use at most AVX2
                    if wide vectors slow down your processor.
                    """)
            .getBoolean(true, false);
    public static final boolean fastDeflate = new ConfigSystem.ConfigAccessor()
            .key("ioSystem.fastDeflate")
            .comment("""
                    Trade larger region files for faster saves with the native zlib encoder.
                    Uses libdeflate's fastest parser instead of level 5. Files remain readable by vanilla.
                    Only applies when ioSystem.nativeDeflate and native acceleration are enabled.
                    """)
            .getBoolean(false, false);
    private static final boolean enabled;

    static {
        System.setProperty("com.ishland.c2me.opts.natives_math.duringGameInit", "true");
        boolean configured = new ConfigSystem.ConfigAccessor()
                .key("vanillaWorldGenOptimizations.nativeAcceleration.enabled")
                .comment("""
                        Enable the use of bundled native libraries to accelerate world generation
                        """)
                .getBoolean(true, false);
        boolean actuallyEnabled = false;
        if (configured) {
            try {
                actuallyEnabled = Class.forName("com.ishland.c2me.opts.natives_math.common.NativeLoader").getField("lookup").get(null) != null;
            } catch (Throwable t) {
                t.printStackTrace();
            }
        }
        enabled = actuallyEnabled;
    }

}
