// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.general.common.fiddle;

// Snapshot of the v5 nearestColumn implementation for the standalone comparison.
final class CachedBiomeFiddleV5 {

    private CachedBiomeFiddleV5() {
    }

    /**
     * Finds two or four consecutive y samples within one interpolation cell. Each winner occupies
     * three bits, starting with the lowest y in the low bits.
     */
    public static int nearestColumn(double[] fiddle, int base, int ySize, double x, double y, double z,
                                    boolean fullColumn) {
        double best0 = Double.POSITIVE_INFINITY;
        double best1 = Double.POSITIVE_INFINITY;
        double best2 = Double.POSITIVE_INFINITY;
        double best3 = Double.POSITIVE_INFINITY;
        int corner0 = 0;
        int corner1 = 0;
        int corner2 = 0;
        int corner3 = 0;
        final int xStride = ySize * 6;
        for (int corner = 0; corner < 8; ++corner) {
            final int offsetX = corner >> 2;
            final int offsetY = (corner >> 1) & 1;
            final int offsetZ = corner & 1;
            final int index = 3 * (base + offsetX * xStride + offsetY + offsetZ * ySize);
            final double xx = square((x - offsetX) + fiddle[index]);
            final double zz = square((z - offsetZ) + fiddle[index + 2]);
            // Inserting a nonnegative y square cannot reduce (xx + yy) + zz.
            final double lower = xx + zz;
            if (lower >= best0 && lower >= best1 && (!fullColumn || (lower >= best2 && lower >= best3))) {
                continue;
            }

            final double dy = y - offsetY;
            final double jitterY = fiddle[index + 1];
            final double distance0 = (xx + square(dy + jitterY)) + zz;
            if (distance0 < best0) {
                best0 = distance0;
                corner0 = corner;
            }
            final double distance1 = (xx + square((dy + 0.25) + jitterY)) + zz;
            if (distance1 < best1) {
                best1 = distance1;
                corner1 = corner;
            }
            if (fullColumn) {
                final double distance2 = (xx + square((dy + 0.5) + jitterY)) + zz;
                if (distance2 < best2) {
                    best2 = distance2;
                    corner2 = corner;
                }
                final double distance3 = (xx + square((dy + 0.75) + jitterY)) + zz;
                if (distance3 < best3) {
                    best3 = distance3;
                    corner3 = corner;
                }
            }
        }
        return corner0 | (corner1 << 3) | (corner2 << 6) | (corner3 << 9);
    }

    private static double square(double x) {
        return x * x;
    }
}
