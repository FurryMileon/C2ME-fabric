// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.dungeon.mixin;

import com.ishland.c2me.opts.worldgen.kernels.dungeon.DungeonValidation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.MonsterRoomFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = MonsterRoomFeature.class, remap = false)
public abstract class MixinMonsterRoomFeature {
    // First store of dx: both size draws and all bounds are set, but the
    // validation loop has not made any reads. Placement initializes its own dx.
    @ModifyVariable(method = "place", at = @At(value = "STORE", ordinal = 0), index = 16, require = 0, allow = 1)
    private int c2me$validateRoom(int dx, WorldGenLevel level, ChunkGenerator generator, RandomSource random,
                                  BlockPos origin, @Local(index = 9) int maxX, @Local(index = 13) int minZ,
                                  @Local(index = 14) int maxZ, @Local(index = 15) LocalIntRef holeCount) {
        int openings = DungeonValidation.openings(level, origin, dx, maxX, minZ, maxZ);
        if (openings < 0) return dx;
        holeCount.set(openings);
        // Skip the first loop only; use the game's existing acceptance branch.
        return maxX + 1;
    }
}
