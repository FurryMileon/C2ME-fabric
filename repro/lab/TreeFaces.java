// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.vanilla.common.crown;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Random;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;

public final class TreeFaces {
    private record Face(Direction direction, int x, int y, int z) {}

    private interface Occupied {
        boolean at(int x, int y, int z);
    }

    private final Crown crown = new Crown();
    private final Field storage = BitSetDiscreteVoxelShape.class.getDeclaredField("storage");
    private int cases;

    private TreeFaces() throws ReflectiveOperationException {
        storage.setAccessible(true);
    }

    private void compare(String name, BitSetDiscreteVoxelShape shape, boolean fits) throws IllegalAccessException {
        if (crown.prepare(shape, (BitSet) storage.get(shape)) != fits) {
            throw new AssertionError(name + ": expected mask admission " + fits);
        }
        if (fits) {
            var expected = new ArrayList<Face>();
            shape.forAllFaces((d, x, y, z) -> expected.add(new Face(d, x, y, z)));
            int[] index = {0};
            crown.emit((d, x, y, z) -> {
                var actual = new Face(d, x, y, z);
                int i = index[0]++;
                Face wanted = i < expected.size() ? expected.get(i) : null;
                if (!actual.equals(wanted)) {
                    throw new AssertionError(name + ": face " + i + ": expected " + wanted + ", got " + actual);
                }
            });
            if (index[0] != expected.size()) {
                throw new AssertionError(name + ": expected " + expected.size() + " faces, got " + index[0]);
            }
        }
        ++cases;
    }

    private void compare(String name, int sx, int sy, int sz, boolean fits, Occupied occupied) throws IllegalAccessException {
        var shape = new BitSetDiscreteVoxelShape(sx, sy, sz);
        for (int x = 0; x < sx; ++x) {
            for (int y = 0; y < sy; ++y) {
                for (int z = 0; z < sz; ++z) {
                    if (occupied.at(x, y, z)) shape.fill(x, y, z);
                }
            }
        }
        compare(name, shape, fits);
    }

    private void run() throws ReflectiveOperationException {
        compare("single voxel", 1, 1, 1, true, (x, y, z) -> true);
        for (var axis : Direction.Axis.values()) {
            compare("63 full along " + axis, axis.choose(63, 2, 4), axis.choose(4, 63, 2), axis.choose(2, 4, 63), true,
                    (x, y, z) -> true);
            compare("63 broken along " + axis, axis.choose(63, 2, 4), axis.choose(4, 63, 2), axis.choose(2, 4, 63), true,
                    (x, y, z) -> (axis.choose(x, y, z) & 1) == 0);
            compare("64 fallback along " + axis, axis.choose(64, 2, 4), axis.choose(4, 64, 2), axis.choose(2, 4, 64), false,
                    (x, y, z) -> axis.choose(x, y, z) == 63);
        }
        compare("volume limit", 32, 32, 32, true, (x, y, z) -> (x + 2 * y + 3 * z) % 13 == 0);
        compare("over volume limit", 32, 32, 33, false, (x, y, z) -> x == y && y == z);
        compare("zero span", 2, 0, 3, false, (x, y, z) -> false);
        var spilled = new BitSetDiscreteVoxelShape(2, 2, 2);
        spilled.fill(2, 0, 0);
        compare("occupancy outside volume", spilled, false);
        var aliased = new BitSetDiscreteVoxelShape(2, 2, 2);
        aliased.fill(0, 0, 2);
        compare("stored bounds outside volume", aliased, false);
        compare("smaller after dense", 7, 3, 5, true, (x, y, z) -> x == 6 && y == 2 && z == 4);
        compare("empty after nonempty", 13, 11, 5, true, (x, y, z) -> false);

        var random = new Random(20261216L);
        for (int i = 0; i < 300; ++i) {
            int sx = 1 + random.nextInt(19);
            int sy = 1 + random.nextInt(23);
            int sz = 1 + random.nextInt(17);
            int density = random.nextInt(101);
            compare("random " + i + " (" + sx + "x" + sy + "x" + sz + ")", sx, sy, sz, true,
                    (x, y, z) -> random.nextInt(100) < density);
        }
        System.out.println("Ordered tree faces match vanilla (" + cases + " cases)");
    }

    public static void main(String[] args) throws ReflectiveOperationException {
        new TreeFaces().run();
    }
}
