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

package com.ishland.c2me.opts.natives_math.common;

import com.ishland.c2me.base.common.theinterface.INativeOreColumns;
import com.ishland.c2me.base.common.theinterface.ITerrainMinimum;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;

public class Bindings {

    private static MethodHandle bind(MethodHandle template, String prefix) {
        return template.bindTo(NativeLoader.lookup.find(prefix + NativeLoader.currentMachineTarget.getSuffix()).get());
    }

    private static final MethodHandle MH_c2me_natives_noise_perlin_sample_legacy_area = bind(BindingsTemplate.c2me_natives_noise_perlin_sample_legacy_area, "c2me_natives_noise_perlin_sample_legacy_area");

    public static void c2me_natives_noise_perlin_sample_legacy_area(final MemorySegment fusedPermutationTable,
                                                                    final double originX, final double originY, final double originZ,
                                                                    final double yScale, final MemorySegment output,
                                                                    final int sizeX, final int sizeY, final int sizeZ,
                                                                    final int minBlockX, final int minBlockY, final int minBlockZ,
                                                                    final int stepBlockX, final int stepBlockY, final int stepBlockZ,
                                                                    final double scaleXz, final double scaleY, final float outputScale) {
        try {
            MH_c2me_natives_noise_perlin_sample_legacy_area.invokeExact(fusedPermutationTable, originX, originY, originZ, yScale, output, sizeX,
                    sizeY, sizeZ, minBlockX, minBlockY, minBlockZ, stepBlockX, stepBlockY, stepBlockZ, scaleXz, scaleY, outputScale);
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    private static final MethodHandle MH_c2me_natives_noise_perlin_sample_base_area = bind(BindingsTemplate.c2me_natives_noise_perlin_sample_base_area, "c2me_natives_noise_perlin_sample_base_area");

    public static void c2me_natives_noise_perlin_sample_base_area(final MemorySegment fusedPermutationTable,
                                                                  final double originX, final double originY, final double originZ,
                                                                  final MemorySegment output,
                                                                  final int sizeX, final int sizeY, final int sizeZ,
                                                                  final int minBlockX, final int minBlockY, final int minBlockZ,
                                                                  final int stepBlockX, final int stepBlockY, final int stepBlockZ,
                                                                  final double scaleXz, final double scaleY, final float outputScale) {
        try {
            MH_c2me_natives_noise_perlin_sample_base_area.invokeExact(fusedPermutationTable, originX, originY, originZ, output, sizeX,
                    sizeY, sizeZ, minBlockX, minBlockY, minBlockZ, stepBlockX, stepBlockY, stepBlockZ, scaleXz, scaleY, outputScale);
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    private static final MethodHandle MH_c2me_natives_noise_perlin_sample_shifted_legacy_area = bind(BindingsTemplate.c2me_natives_noise_perlin_sample_shifted_legacy_area, "c2me_natives_noise_perlin_sample_shifted_legacy_area");

    public static void c2me_natives_noise_perlin_sample_shifted_legacy_area(final MemorySegment fusedPermutationTable,
                                                                            final double originX, final double originY, final double originZ,
                                                                            final double yScale, final MemorySegment output,
                                                                            final int sizeX, final int sizeY, final int sizeZ,
                                                                            final int minBlockX, final int minBlockY, final int minBlockZ,
                                                                            final int stepBlockX, final int stepBlockY, final int stepBlockZ,
                                                                            final double preScaleXz, final double preScaleY,
                                                                            final MemorySegment shiftX, final MemorySegment shiftY, final MemorySegment shiftZ,
                                                                            final double scaleXz, final double scaleY, final float outputScale) {
        try {
            MH_c2me_natives_noise_perlin_sample_shifted_legacy_area.invokeExact(fusedPermutationTable, originX, originY, originZ, yScale, output, sizeX,
                    sizeY, sizeZ, minBlockX, minBlockY, minBlockZ, stepBlockX, stepBlockY, stepBlockZ, preScaleXz, preScaleY, shiftX, shiftY, shiftZ, scaleXz, scaleY, outputScale);
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    private static final MethodHandle MH_c2me_natives_noise_perlin_sample_shifted_base_area = bind(BindingsTemplate.c2me_natives_noise_perlin_sample_shifted_base_area, "c2me_natives_noise_perlin_sample_shifted_base_area");

    public static void c2me_natives_noise_perlin_sample_shifted_base_area(final MemorySegment fusedPermutationTable,
                                                                          final double originX, final double originY, final double originZ,
                                                                          final MemorySegment output,
                                                                          final int sizeX, final int sizeY, final int sizeZ,
                                                                          final int minBlockX, final int minBlockY, final int minBlockZ,
                                                                          final int stepBlockX, final int stepBlockY, final int stepBlockZ,
                                                                          final double preScaleXz, final double preScaleY,
                                                                          final MemorySegment shiftX, final MemorySegment shiftY, final MemorySegment shiftZ,
                                                                          final double scaleXz, final double scaleY, final float outputScale) {
        try {
            MH_c2me_natives_noise_perlin_sample_shifted_base_area.invokeExact(fusedPermutationTable, originX, originY, originZ, output, sizeX,
                    sizeY, sizeZ, minBlockX, minBlockY, minBlockZ, stepBlockX, stepBlockY, stepBlockZ, preScaleXz, preScaleY, shiftX, shiftY, shiftZ, scaleXz, scaleY, outputScale);
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    private static final MethodHandle MH_c2me_natives_end_islands_sample = bind(BindingsTemplate.c2me_natives_end_islands_sample, "c2me_natives_end_islands_sample");
    private static final MethodHandle MH_c2me_natives_end_islands_sample_ptr = bind(BindingsTemplate.c2me_natives_end_islands_sample_ptr, "c2me_natives_end_islands_sample");

    public static float c2me_natives_end_islands_sample(MemorySegment data, int x, int z) {
        try {
            return (float) MH_c2me_natives_end_islands_sample.invokeExact(data, x, z);
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }
    }

    public static float c2me_natives_end_islands_sample(long data_ptr, int x, int z) {
        try {
            return (float) MH_c2me_natives_end_islands_sample_ptr.invokeExact(data_ptr, x, z);
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }
    }

    private static final MethodHandle MH_c2me_natives_biome_access_sample = bind(BindingsTemplate.c2me_natives_biome_access_sample, "c2me_natives_biome_access_sample");

    public static int c2me_natives_biome_access_sample(long seed, int x, int y, int z) {
        try {
            return (int) MH_c2me_natives_biome_access_sample.invokeExact(seed, x, y, z);
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }
    }

    private static final MethodHandle MH_c2me_natives_aquifer_refreshDistPosIdx = bind(BindingsTemplate.c2me_natives_aquifer_refreshDistPosIdx, "c2me_natives_aquifer_refreshDistPosIdx");
    private static final MethodHandle MH_c2me_natives_aquifer_refreshDistPosIdx_ptr = bind(BindingsTemplate.c2me_natives_aquifer_refreshDistPosIdx_ptr, "c2me_natives_aquifer_refreshDistPosIdx");

    public static void c2me_natives_aquifer_refreshDistPosIdx(MemorySegment packedBlockPositions, MemorySegment res, MemorySegment aquiferData, int x, int y, int z) {
        try {
            MH_c2me_natives_aquifer_refreshDistPosIdx.invokeExact(packedBlockPositions, res, aquiferData, x, y, z);
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    public static void c2me_natives_aquifer_refreshDistPosIdx(long packedBlockPositions_ptr, long res_ptr, long aquiferData_ptr, int x, int y, int z) {
        try {
            MH_c2me_natives_aquifer_refreshDistPosIdx_ptr.invokeExact(packedBlockPositions_ptr, res_ptr, aquiferData_ptr, x, y, z);
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }
    }

    private static final MethodHandle MH_c2me_natives_biome_search_tree_calc_args = bind(BindingsTemplate.c2me_natives_biome_search_tree_calc_args, "c2me_natives_biome_search_tree_calc_args");
    private static final MethodHandle MH_c2me_natives_biome_search_tree_calc_args_ptr = bind(BindingsTemplate.c2me_natives_biome_search_tree_calc_args_ptr, "c2me_natives_biome_search_tree_calc_args");

    public static int c2me_natives_biome_search_tree_calc_args(MemorySegment nodes, int nodes_c, int tree_depth, short p0, short p1, short p2, short p3, short p4, short p5, short p6) {
        try {
            return (int) MH_c2me_natives_biome_search_tree_calc_args.invokeExact(nodes, nodes_c, tree_depth, p0, p1, p2, p3, p4, p5, p6);
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }
    }

    public static int c2me_natives_biome_search_tree_calc_args(long nodes_ptr, int nodes_c, int tree_depth, short p0, short p1, short p2, short p3, short p4, short p5, short p6) {
        try {
            return (int) MH_c2me_natives_biome_search_tree_calc_args_ptr.invokeExact(nodes_ptr, nodes_c, tree_depth, p0, p1, p2, p3, p4, p5, p6);
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }
    }

//    private static final MethodHandle MH_c2me_natives_fnlGetNoise3D = bind(BindingsTemplate.c2me_natives_fnlGetNoise3D, "c2me_natives_fnlGetNoise3D");
//    private static final MethodHandle MH_c2me_natives_fnlGetNoise3D_ptr = bind(BindingsTemplate.c2me_natives_fnlGetNoise3D_ptr, "c2me_natives_fnlGetNoise3D");

    public static float c2me_natives_fnlGetNoise3D(MemorySegment state, double x, double y, double z) {
        throw new AbstractMethodError();
//        try {
//            return (float) MH_c2me_natives_fnlGetNoise3D.invokeExact(state, x, y, z);
//        } catch (Throwable e) {
//            throw new RuntimeException(e);
//        }
    }

    public static float c2me_natives_fnlGetNoise3D(long state_ptr, double x, double y, double z) {
        throw new AbstractMethodError();
//        try {
//            return (float) MH_c2me_natives_fnlGetNoise3D_ptr.invokeExact(state_ptr, x, y, z);
//        } catch (Throwable e) {
//            throw new RuntimeException(e);
//        }
    }

    private static final MethodHandle UPSCALE_5X49X5 = NativeLoader.lookup
            .find("c2me_natives_upscale_5x49x5" + NativeLoader.currentMachineTarget.getSuffix())
            .map(address -> NativeLoader.linker.downcallHandle(address,
                    FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS), Linker.Option.critical(true)))
            .orElse(null);

    public static boolean upscale5x49x5(float[] input, float[] output) {
        if (UPSCALE_5X49X5 == null || input == output || input.length < 5 * 49 * 5 || output.length < 16 * 384 * 16) {
            return false;
        }
        try {
            UPSCALE_5X49X5.invokeExact(MemorySegment.ofArray(input), MemorySegment.ofArray(output));
            return true;
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    private static final MethodHandle RIDGE_5X49X5 = NativeLoader.lookup
            .find("c2me_natives_ridge_5x49x5" + NativeLoader.currentMachineTarget.getSuffix())
            .map(address -> NativeLoader.linker.downcallHandle(address, FunctionDescriptor.ofVoid(
                    ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                    ValueLayout.ADDRESS, ValueLayout.JAVA_FLOAT, ValueLayout.JAVA_FLOAT,
                    ValueLayout.JAVA_FLOAT, ValueLayout.JAVA_FLOAT), Linker.Option.critical(true)))
            .orElse(null);

    public static boolean ridge5x49x5(float[] p, float[] w, float[] a, float[] b, float[] output,
                                     float lo, float hi, float flat, float factor) {
        if (RIDGE_5X49X5 == null || p == output || w == output || a == output || b == output
                || p.length < 1225 || w.length < 1225 || a.length < 1225 || b.length < 1225 || output.length < 98304) {
            return false;
        }
        try {
            RIDGE_5X49X5.invokeExact(MemorySegment.ofArray(p), MemorySegment.ofArray(w),
                    MemorySegment.ofArray(a), MemorySegment.ofArray(b), MemorySegment.ofArray(output),
                    lo, hi, flat, factor);
            return true;
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    private static final MethodHandle FLAT_MINIMUM = NativeLoader.lookup
            .find("c2me_natives_flat_minimum" + NativeLoader.currentMachineTarget.getSuffix())
            .map(address -> NativeLoader.linker.downcallHandle(address, FunctionDescriptor.of(
                    ValueLayout.JAVA_BOOLEAN, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                    ValueLayout.JAVA_FLOAT, ValueLayout.JAVA_FLOAT, ValueLayout.JAVA_FLOAT, ValueLayout.JAVA_FLOAT),
                    Linker.Option.critical(true)))
            .orElse(null);

    public static boolean flatMinimum(float[] terrain, float[] gate, float[] output,
                                      float lo, float hi, float flat, float zero) {
        if (FLAT_MINIMUM == null || terrain == output || gate == output
                || terrain.length < 1225 || gate.length < 1225 || output.length < 98304) return false;
        try {
            return (boolean) FLAT_MINIMUM.invokeExact(MemorySegment.ofArray(terrain), MemorySegment.ofArray(gate),
                    MemorySegment.ofArray(output), lo, hi, flat, zero);
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    private static final MethodHandle FINAL_DENSITY = NativeLoader.lookup
            .find("c2me_natives_final_density" + NativeLoader.currentMachineTarget.getSuffix())
            .map(address -> NativeLoader.linker.downcallHandle(address, FunctionDescriptor.ofVoid(
                    ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                    ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_FLOAT, ValueLayout.JAVA_FLOAT,
                    ValueLayout.JAVA_FLOAT, ValueLayout.JAVA_FLOAT, ValueLayout.JAVA_FLOAT), Linker.Option.critical(true)))
            .orElse(null);
    public static final ITerrainMinimum.Kernel TERRAIN_MINIMUM = FINAL_DENSITY == null ? null : Bindings::finalDensity;

    private static boolean finalDensity(float[] terrain, float[] gate, float[] width, float[] first, float[] second,
                                        float[] output, float lo, float hi, float flat, float factor, float zero) {
        if (terrain == output || gate == output || width == output || first == output || second == output
                || terrain.length < 1225 || gate.length < 1225 || width.length < 1225
                || first.length < 1225 || second.length < 1225 || output.length < 98304) return false;
        try {
            FINAL_DENSITY.invokeExact(MemorySegment.ofArray(terrain), MemorySegment.ofArray(gate),
                    MemorySegment.ofArray(width), MemorySegment.ofArray(first), MemorySegment.ofArray(second),
                    MemorySegment.ofArray(output), lo, hi, flat, factor, zero);
            return true;
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    private static final MethodHandle BUFFER_ADD = bufferKernel("add",
            FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
    private static final MethodHandle BUFFER_MIN = bufferKernel("min",
            FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
    private static final MethodHandle BUFFER_SQUEEZE = bufferKernel("squeeze",
            FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
    public static final boolean BUFFER_KERNELS = BUFFER_ADD != null && BUFFER_MIN != null && BUFFER_SQUEEZE != null;

    private static MethodHandle bufferKernel(String name, FunctionDescriptor descriptor) {
        return NativeLoader.lookup
                .find("c2me_natives_buffer_" + name + NativeLoader.currentMachineTarget.getSuffix())
                .map(address -> NativeLoader.linker.downcallHandle(address, descriptor, Linker.Option.critical(true)))
                .orElse(null);
    }

    // The callers have checked that both segments hold count floats and do not overlap.
    public static void bufferAdd(MemorySegment out, MemorySegment other, int count) {
        try {
            BUFFER_ADD.invokeExact(out, other, count);
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    public static void bufferMin(MemorySegment out, MemorySegment other, int count) {
        try {
            BUFFER_MIN.invokeExact(out, other, count);
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    public static void bufferSqueeze(MemorySegment out, int count) {
        try {
            BUFFER_SQUEEZE.invokeExact(out, count);
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    private static final MethodHandle AQUIFER_AIR_SUFFIX = NativeLoader.lookup
            .find("c2me_natives_aquifer_air_suffix" + NativeLoader.currentMachineTarget.getSuffix())
            .map(address -> NativeLoader.linker.downcallHandle(address, FunctionDescriptor.of(
                    ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT),
                    Linker.Option.critical(true)))
            .orElse(null);

    public static int aquiferAirSuffix(float[] densities, int offset, int count) {
        if (AQUIFER_AIR_SUFFIX == null || count < 8 || count > 4096 || offset < 0 || offset > densities.length - count) {
            return 0;
        }
        try {
            return (int) AQUIFER_AIR_SUFFIX.invokeExact(MemorySegment.ofArray(densities), offset, count);
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    private static final MethodHandle AQUIFER_OPENINGS = NativeLoader.lookup
            .find("c2me_natives_aquifer_openings" + NativeLoader.currentMachineTarget.getSuffix())
            .map(address -> NativeLoader.linker.downcallHandle(address, FunctionDescriptor.ofVoid(
                    ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS),
                    Linker.Option.critical(true)))
            .orElse(null);

    public static boolean aquiferOpenings(float[] densities, int offset, int count, long[] masks) {
        if (AQUIFER_OPENINGS == null || count <= 0 || count > 4096 || offset < 0
                || offset > densities.length - count || masks.length < (count + 63) >>> 6) return false;
        try {
            AQUIFER_OPENINGS.invokeExact(MemorySegment.ofArray(densities), offset, count, MemorySegment.ofArray(masks));
            return true;
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    private static final MethodHandle AQUIFER_COLUMN = NativeLoader.lookup
            .find("c2me_natives_aquifer_column" + NativeLoader.currentMachineTarget.getSuffix())
            .map(address -> NativeLoader.linker.downcallHandle(address, FunctionDescriptor.ofVoid(
                    ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT), Linker.Option.critical(true)))
            .orElse(null);

    public static boolean rankAquiferColumn(short[] positions, int[] out, int base, int width, int stride, int bx, int bz) {
        long last = (long) base + 2L * stride + width + 1;
        if (AQUIFER_COLUMN == null || out.length < 64 || base < 0 || width <= 0 || stride <= 0
                || last >= positions.length || last > 65535 || bx < -20 || bx > -5 || bz < -20 || bz > -5) {
            return false;
        }
        try {
            AQUIFER_COLUMN.invokeExact(MemorySegment.ofArray(positions), MemorySegment.ofArray(out),
                    base, width, stride, bx, bz);
            return true;
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    private static final MethodHandle ORE_COLUMNS = NativeLoader.lookup
            .find("c2me_natives_ore_columns" + NativeLoader.currentMachineTarget.getSuffix())
            .map(address -> NativeLoader.linker.downcallHandle(address, FunctionDescriptor.of(
                    ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                    ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT), Linker.Option.critical(true)))
            .orElse(null);
    public static final boolean ORE_COLUMNS_AVAILABLE = ORE_COLUMNS != null;

    public static long oreColumns(double[] spheres, int[] low, int[] high,
                                  int size, int lowest, int highest, int x, int z, int width) {
        if (ORE_COLUMNS == null || size <= 0 || size > 64 || spheres.length < size * 4
                || width <= 0 || width > 26 || low == high
                || low.length < width * width + 3 || high.length < width * width + 3) {
            return INativeOreColumns.UNAVAILABLE;
        }
        try {
            return (long) ORE_COLUMNS.invokeExact(MemorySegment.ofArray(spheres), MemorySegment.ofArray(low),
                    MemorySegment.ofArray(high), size, lowest, highest, x, z, width);
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    private static final MethodHandle BIOME_FIDDLE_SECTION = NativeLoader.lookup
            .find("c2me_natives_biome_fiddle_section" + NativeLoader.currentMachineTarget.getSuffix())
            .map(address -> NativeLoader.linker.downcallHandle(address, FunctionDescriptor.of(
                    ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
                    ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS), Linker.Option.critical(true)))
            .orElse(null);

    public static int biomeFiddleSection(byte[] cells, int height, int first, long seed, int x, int y, int z,
                                         double[] jitters, byte[] section, int[] palette) {
        if (BIOME_FIDDLE_SECTION == null || first < 0 || first + 6L > height || cells.length < 36L * height
                || jitters.length < 648 || cells == section || section.length < 4096 || palette.length < 64) {
            return 0;
        }
        try {
            return (int) BIOME_FIDDLE_SECTION.invokeExact(MemorySegment.ofArray(cells), height, first, seed, x, y, z,
                    MemorySegment.ofArray(jitters), MemorySegment.ofArray(section), MemorySegment.ofArray(palette));
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }
}
