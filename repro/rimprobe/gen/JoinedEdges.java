// SPDX-License-Identifier: LGPL-3.0-only
package gen.rimprobe;

import java.security.MessageDigest;
import java.util.HexFormat;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.densityfunction.*;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;

final class JoinedEdges {
    private static DensityVolume grid(int x, int z) {
        return new DensityVolume(5, 49, 5, x, -64, z, 4, 8, 4);
    }

    private static long[] masks() throws Exception {
        return (long[]) Class.forName("coverage.Events").getMethod("blendMasks").invoke(null);
    }

    static void verify() throws Exception {
        boolean measure = "1".equals(System.getenv("RIM_MASKS"));
        long[] before = measure ? masks() : null;
        var hash = MessageDigest.getInstance("SHA-256");
        var recipe = new BlendedNoise(.25, .125, 80, 160, 8);
        var out = DensityBuffer.createUnpooled(1225);
        var full = DensityBuffer.createUnpooled(1225);
        int checked = 0;
        for (long seed : new long[]{0L, 20261212L, -635145482793551L}) {
            for (int x : new int[]{0, -16, -29999952, 29999952}) {
                int z = -x;
                var center = grid(x,z);
                var ctx = SamplerContext.builder().useBufferArena(new DensityBufferPool(8)).build();
                var fresh = recipe.compileSampler(RandomSource.create(seed));
                fresh.sampleVolume(ctx, full, center);
                for (int mask = 0; mask < 16; ++mask) {
                    var a = recipe.compileSampler(RandomSource.create(seed));
                    for (int bit = 0; bit < 4; ++bit) {
                        if ((mask & (1 << bit)) == 0) continue;
                        int delta = (bit & 1) == 0 ? -16 : 16;
                        a.sampleVolume(ctx, out, bit < 2 ? grid(x + delta,z) : grid(x,z + delta));
                    }
                    out.fill(Float.NaN);
                    a.sampleVolume(ctx, out, center);
                    for (int i = 0; i < full.size(); ++i) {
                        int b = Float.floatToRawIntBits(out.get(i));
                        if (b != Float.floatToRawIntBits(full.get(i))) throw new AssertionError("blend mismatch " + x + " " + seed + " " + mask + " " + i);
                        for (int k = 0; k < 32; k += 8) hash.update((byte)(b >>> k));
                        checked++;
                    }
                }
            }
        }
        if (measure) {
            long[] after = masks();
            for (int i = 0; i < after.length; i++) {
                after[i] -= before[i];
                if (after[i] != (i == 0 ? 408 : 12)) throw new AssertionError("Unexpected blend occupancy " + java.util.Arrays.toString(after));
            }
            System.out.println("RIM_MASKS " + java.util.Arrays.toString(after));
        }
        System.out.println("RIM_CHECK route=blend masks=16 values=" + checked + " sha256=" + HexFormat.of().formatHex(hash.digest()));
    }
}
