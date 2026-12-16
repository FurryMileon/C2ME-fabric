// SPDX-License-Identifier: LGPL-3.0-only
package com.ishland.c2me.opts.worldgen.kernels.sculk.mixin;

import com.ishland.c2me.opts.worldgen.kernels.sculk.WorldgenHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.SculkSpreader;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

@Mixin(value = SculkSpreader.class, remap = false)
public abstract class MixinSculkCursors {
    @Shadow @Final private boolean isWorldGeneration;
    @Shadow private List<SculkSpreader.ChargeCursor> cursors;

    @Inject(method = "updateCursors", at = @At("HEAD"), cancellable = true, require = 0)
    private void c2me$advanceCursors(LevelAccessor level, BlockPos origin, RandomSource random, boolean spread, CallbackInfo ci) {
        if (!isWorldGeneration || level == null || level.getClass() != WorldGenRegion.class
                || ((Object) this).getClass() != SculkSpreader.class || !WorldgenHooks.PLAIN_EVENTS
                || cursors.getClass() != ArrayList.class || cursors.isEmpty()) return;
        // getCursors exposes the list. A foreign cursor can observe calls from the
        // particle code even if levelEvent itself is empty. Decide before any update.
        for (int i = 0; i < cursors.size(); i++) {
            var cursor = cursors.get(i);
            if (cursor == null || cursor.getClass() != SculkSpreader.ChargeCursor.class
                    || cursor.getPos() == null || cursor.getPos().getClass() != BlockPos.class) return;
        }

        // Worldgen never merges cursors. Both maps only contribute to levelEvent,
        // a no-op on a plain WorldGenRegion. Keep the old list visible to updates
        // (including reentry), and publish survivors only after a successful pass.
        var survivors = new ArrayList<SculkSpreader.ChargeCursor>(cursors.size());
        for (var cursor : cursors) {
            var access = (ChargeCursorAccess) cursor;
            if (access.c2me$unreasonable(origin)) continue;
            cursor.update(level, origin, random, (SculkSpreader) (Object) this, spread);
            if (access.c2me$charge() > 0) survivors.add(cursor);
        }
        cursors = survivors;
        ci.cancel();
    }
}
