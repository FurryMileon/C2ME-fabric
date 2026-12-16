// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.vanilla.common.disk;

import java.util.Random;

public final class DiskCases {
    private static long scalar(long word, int ids, int size) {
        long expected = 0;
        for (int x = 0; x < 16; x++) {
            int id = (int) (word >>> (x * 4)) & 15;
            if (id >= size || (ids & (1 << id)) != 0) expected |= 1L << (x * 4);
        }
        return expected;
    }

    private static void compare(long word, int ids, int size) {
        long expected = scalar(word, ids, size), actual = DiskRows.candidates(word, ids, size);
        if (expected != actual) throw new AssertionError("row=" + Long.toHexString(word) + " targets=" + ids + " size=" + size);
    }

    public static void main(String[] args) {
        var random = new Random(20261216L);
        int masks = 0;
        for (int id = 0; id < 16; id++) {
            for (int x = 0; x < 15; x++) {
                int shift = 4 * x;
                for (int pair = 0; pair < 256; pair++) {
                    long word = (random.nextLong() & ~(255L << shift)) | ((long) pair << shift);
                    compare(word, 1 << id, 16);
                    masks++;
                }
            }
        }
        for (int size = 1; size <= 16; size++) {
            for (int i = 0; i < 8192; i++) {
                long word = random.nextLong();
                int ids = random.nextInt(1 << size);
                compare(word, ids, size);
                masks++;
            }
        }
        for (int from = 0; from < 16; from++) {
            for (int to = from; to < 16; to++) {
                long area = DiskRows.columns(from, to);
                for (int x = from; x <= to; x++) {
                    if (area == 0 || DiskRows.firstColumn(area) != x) throw new AssertionError("row column " + x);
                    area &= area - 1;
                }
                if (area != 0) throw new AssertionError("out-of-range lane");
            }
        }
        int paths = 0;
        for (int r = 0; r <= DiskRows.MAX_RADIUS; r++) {
            for (int center = -32; center <= 32; center++) {
                for (int dz = -r; dz <= r; dz++) {
                    int width = DiskRows.halfWidth(r, dz);
                    int expected = center - r;
                    for (int x = center - width; x <= center + width;) {
                        int end = Math.min(center + width, x | 15);
                        long area = DiskRows.columns(x & 15, end & 15);
                        for (; area != 0; area &= area - 1) {
                            int actual = (x & ~15) + DiskRows.firstColumn(area);
                            while (expected <= center + r && (expected - center) * (expected - center) + dz * dz > r * r)
                                expected++;
                            if (expected > center + r || actual != expected++) throw new AssertionError("disk row order");
                        }
                        x = end + 1;
                    }
                    while (expected <= center + r) {
                        int dx = expected++ - center;
                        if (dx * dx + dz * dz <= r * r) throw new AssertionError("missing disk column");
                    }
                }
                paths++;
            }
        }
        System.out.println("Disk masks: " + masks + ", circle paths: " + paths);
    }
}
