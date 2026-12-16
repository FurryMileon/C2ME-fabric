// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.surface;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;

/** An exclusion proof for one already-sampled rule, valid only inside its owning context. */
public final class OreWitness implements RuleEvaluator {
    public interface Grid {
        DensityVolume c2me$volume();
        DensityBuffer c2me$buffer();
    }

    public interface Compact {
        OreWitness c2me$witness(RuleEvaluator original);
    }

    private final MaterialRuleContext context;
    private final DensityVolume volume;
    private final RuleEvaluator original;
    // The certificate covers 64 positions of a single column. A set bit means
    // "call vanilla", not "place ore": richness, gap and RNG still run there.
    private final long[] live;
    private final int words;

    public static RuleEvaluator link(MaterialRuleContext context, Grid grid, RuleEvaluator original) {
        if (grid instanceof Compact compact) {
            OreWitness witness = compact.c2me$witness(original);
            if (witness != null) return witness;
        }
        DensityVolume volume = grid.c2me$volume();
        DensityBuffer buffer = grid.c2me$buffer();
        if (volume == null || buffer == null || volume.stepBlockX() != 1 || volume.stepBlockZ() != 1
                || volume.stepBlockY() != 1 || volume.sizeY() < 64 || volume.sizeY() > 4096
                || (buffer.getClass() != DensityBuffer.class && buffer.getClass() != ScopedDensityBuffer.class)
                || volume.size() != buffer.size() || volume.size() > 1 << 20) return original;
        return new OreWitness(context, volume, buffer.asArrayUnsafe(), original);
    }

    public OreWitness(MaterialRuleContext context, DensityVolume volume, long[] candidates, RuleEvaluator original) {
        this.context = context;
        this.volume = volume;
        this.original = original;
        this.words = 2;
        this.live = candidates.length == 0 ? null : candidates;
    }

    private OreWitness(MaterialRuleContext context, DensityVolume volume, float[] values, RuleEvaluator original) {
        this.context = context;
        this.volume = volume;
        this.original = original;
        int height = volume.sizeY();
        this.words = (height + 63) >>> 6;
        long[] masks = null;
        int columns = volume.sizeX() * volume.sizeZ();
        for (int col = 0, pos = 0; col < columns; ++col) {
            for (int y = 0; y < height; ++y, ++pos) {
                if (values[pos] <= 0.0f) continue;
                if (masks == null) masks = new long[columns * words];
                masks[col * words + (y >>> 6)] |= 1L << y;
            }
        }
        this.live = masks;
    }

    public boolean matchesGrid(OreWitness next) {
        return context == next.context && words == next.words && volume.equals(next.volume);
    }

    // Linked pairs use the same material context and volume. Most columns
    // cannot match either rule. Check the shared mask once before either call.
    boolean pairedMiss(OreWitness other) {
        if (live != other.live || volume.sizeX() != 16 || volume.sizeZ() != 16) return false;
        int dy = context.blockY() - volume.minBlockY();
        int dx = context.blockX() - volume.minBlockX();
        int dz = context.blockZ() - volume.minBlockZ();
        if ((dx | dz) >>> 4 != 0 || Integer.compareUnsigned(dy, volume.sizeY()) >= 0) return false;
        return live == null || (dy >>> 6) >= words || (live[((dx << 4) + dz) * words + (dy >>> 6)] & (1L << dy)) == 0L;
    }

    // Only a known miss can be shared. After a successful density check the
    // real evaluator may reenter worldgen, so re-read the second witness.
    public BlockState tryPair(OreWitness next, int x, int y, int z) {
        int dy = context.blockY() - volume.minBlockY();
        int dx = context.blockX() - volume.minBlockX();
        int dz = context.blockZ() - volume.minBlockZ();
        if (Integer.compareUnsigned(dy, volume.sizeY()) < 0 && Integer.compareUnsigned(dx, volume.sizeX()) < 0
                && Integer.compareUnsigned(dz, volume.sizeZ()) < 0) {
            if ((dy >>> 6) >= words || (live == null && next.live == null)) return null;
            int word = (dx * volume.sizeZ() + dz) * words + (dy >>> 6);
            long bit = 1L << dy;
            if (live == null || (live[word] & bit) == 0L) {
                return next.live == null || (next.live[word] & bit) == 0L ? null : next.original.tryApply(x,y,z);
            }
        }
        BlockState state = original.tryApply(x,y,z);
        return state != null ? state : next.tryApply(x,y,z);
    }

    @Override public BlockState tryApply(int x, int y, int z) {
        int dy = context.blockY() - volume.minBlockY();
        int dx = context.blockX() - volume.minBlockX();
        int dz = context.blockZ() - volume.minBlockZ();
        if (Integer.compareUnsigned(dy, volume.sizeY()) < 0 && Integer.compareUnsigned(dx, volume.sizeX()) < 0
                && Integer.compareUnsigned(dz, volume.sizeZ()) < 0) {
            if (live == null || (dy >>> 6) >= words) return null;
            int word = (dx * volume.sizeZ() + dz) * words + (dy >>> 6);
            if ((live[word] & (1L << dy)) == 0L) return null;
        }
        return original.tryApply(x, y, z);
    }
}
