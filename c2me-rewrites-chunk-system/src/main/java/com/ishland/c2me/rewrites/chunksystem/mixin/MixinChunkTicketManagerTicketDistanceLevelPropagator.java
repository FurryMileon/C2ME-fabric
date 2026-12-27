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

package com.ishland.c2me.rewrites.chunksystem.mixin;

import com.ishland.c2me.rewrites.chunksystem.common.ducks.TicketDistanceLevelPropagatorExtension;
import com.ishland.c2me.rewrites.chunksystem.common.structs.TicketLevels;
import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import net.minecraft.server.world.TicketDistanceLevelPropagator;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TicketDistanceLevelPropagator.class)
public class MixinChunkTicketManagerTicketDistanceLevelPropagator implements TicketDistanceLevelPropagatorExtension {

    @Shadow @Final private static int UNLOADED;

    @Unique
    private TicketLevels c2me$levels;

    @Unique
    private Long2IntLinkedOpenHashMap c2me$ticketLevelUpdates;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void postInit(CallbackInfo ci) {
        this.c2me$levels = new TicketLevels(UNLOADED);
        // Keep room for a wave of changes instead of shrinking to 16 after each drain.
        this.c2me$ticketLevelUpdates = new Long2IntLinkedOpenHashMap(256);
    }

    /**
     * @author ishland
     * @reason use internal levels
     */
    @Overwrite
    public int getLevel(long id) {
        return this.c2me$levels.get(id);
    }

    /**
     * @author ishland
     * @reason use internal levels, plus defer update
     */
    @Overwrite
    protected void setLevel(long id, int level) {
        this.c2me$levels.set(id, level);
        this.c2me$ticketLevelUpdates.putAndMoveToLast(id, level);
    }

    @Override
    public Long2IntLinkedOpenHashMap c2me$getTicketLevelUpdates() {
        return this.c2me$ticketLevelUpdates;
    }

}
