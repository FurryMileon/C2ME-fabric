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

package com.ishland.c2me.rewrites.chunksystem.common.structs;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import java.util.Arrays;

/**
 * Server-thread storage for the ticket graph. Each relaxation visits a 3x3
 * square. Its neighbours occupy at most four 8x8 tiles, all in different
 * cache slots. Only storage changes: vanilla still orders all relaxations.
 */
public final class TicketLevels {
    private static final long TILE_MASK = ~0x7_00000007L;
    private static final class Tile {
        final long key;
        final int[] levels = new int[64];
        int count;

        Tile(long key, int missing) {
            this.key = key;
            Arrays.fill(levels, missing);
        }
    }

    private final Long2ObjectOpenHashMap<Tile> tiles = new Long2ObjectOpenHashMap<>();
    private final Tile[] cached = new Tile[4];
    private final int unloaded;

    public TicketLevels(int unloaded) {
        this.unloaded = unloaded;
    }

    private static int slot(long pos) {
        return ((int) (pos >>> 3) & 1) | ((int) (pos >>> 34) & 2);
    }

    private static int index(long pos) {
        return ((int) pos & 7) << 3 | ((int) (pos >>> 32) & 7);
    }

    // Only the graph writer populates the cache. External level queries
    // cannot evict the tile currently being propagated.
    private Tile tile(long pos) {
        Tile cachedTile = cached[slot(pos)];
        long key = pos & TILE_MASK;
        return cachedTile != null && cachedTile.key == key ? cachedTile : tiles.get(key);
    }

    public int get(long pos) {
        Tile tile = tile(pos);
        return tile == null ? unloaded + 1 : tile.levels[index(pos)];
    }

    public void set(long pos, int level) {
        Tile tile = tile(pos);
        int index = index(pos);
        if (level >= unloaded) {
            if (tile == null || tile.levels[index] == unloaded + 1) return;
            tile.levels[index] = unloaded + 1;
            if (--tile.count == 0) {
                tiles.remove(tile.key);
                tile = null;
            }
        } else {
            if (tile == null) {
                tile = new Tile(pos & TILE_MASK, unloaded + 1);
                tiles.put(tile.key, tile);
            }
            if (tile.levels[index] == unloaded + 1) tile.count++;
            tile.levels[index] = level;
        }
        cached[slot(pos)] = tile;
    }
}
