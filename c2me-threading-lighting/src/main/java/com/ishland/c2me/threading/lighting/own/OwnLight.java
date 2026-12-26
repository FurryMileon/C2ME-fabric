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

package com.ishland.c2me.threading.lighting.own;

import com.ishland.c2me.base.common.util.ContentVersion;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkProvider;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.chunk.WrapperProtoChunk;
import net.minecraft.world.chunk.light.ChunkLightProvider;
import net.minecraft.world.chunk.light.ChunkSkyLight;
import net.minecraft.world.chunk.light.LightSourceView;

import java.util.Arrays;

/**
 * The light that the sources of one chunk give, over the 3x3 chunks around it, which is as far as it reaches.
 * Light is the maximum over all paths from all sources, so it can be worked out for each chunk's sources by
 * itself, on any thread, and the engine only has to take the maximum with what it has.
 * <p>
 * One thing does not fit this: the sky engine writes the source blocks of a lit column directly and queues
 * nothing from them, so a wave that reaches such a block stops there, while it passes through the source
 * blocks of a column that is not lit yet. Which columns are lit is only known when the light is merged. The
 * sky light therefore stops at all source blocks, remembers where it would have entered a neighbor's, and
 * continues from those of the unlit columns at that point.
 * <p>
 * The levels are found one at a time, from 15 down, for all blocks of a section at once. Sets of positions are
 * laid out as in {@link SectionTraits}; a section's levels are four such sets, one for each bit.
 */
public final class OwnLight {
    /** What merging needs from a light engine. */
    public interface Engine {
        boolean c2me$hasLayer(long section);

        boolean c2me$isColumnLit(long column);

        /**
         * Whether the column may hold light that was not spread as far as it reaches: stored light, or light
         * left next to sections that were removed.
         */
        boolean c2me$isSuspect(long column);

        /** The sky sources of a column are being propagated. */
        void c2me$noteSources(long column);

        /** Whether the column is lit without its sky sources having been propagated. */
        boolean c2me$isLitWithoutSources(long column);

        /** Raises the levels of a section to the given ones, as writing each through the storage would. */
        void c2me$raise(long section, long[] planes);
    }

    private static final int WORDS = SectionTraits.WORDS;
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final int CENTER = 4;
    private static final long WEST_EDGE = 0x0001000100010001L;
    private static final long EAST_EDGE = 0x8000800080008000L;

    private final ChunkProvider provider;
    private final int chunkX;
    private final int chunkZ;
    private final int bottom; // lowest light section
    private final int height; // light sections
    private final Chunk[] chunks = new Chunk[9]; // x + 3 * z
    private final SectionTraits[] traits;
    // Everything this was worked out from. The block engine only looks at what was read before this was handed
    // over: the sky engine's continuation, which may run at the same time, notes its own.
    private final Reads solved;
    private Reads continued;
    private final ChunkSkyLight[] heights = new ChunkSkyLight[9];
    private final int[] heightVersions = new int[9];
    private final int[][] lowest = new int[9][]; // lowest sky source of each column
    private final int[] lowestMin = new int[9];
    private final int[] lowestMax = new int[9];
    private final long[][] sources;
    private final boolean sky;
    private final long[][] blockLight; // per section, null where there is none
    private final long[][] skyLight;
    private final long[][] gates; // levels, at source blocks of neighbors
    private final long[][] gateBlocks;
    private final boolean[] skyFrom; // sections sky light left, which the engine has to have
    private boolean unsupported;

    @SuppressWarnings("unchecked")
    private OwnLight(ChunkProvider provider, ChunkPos pos, int bottomSection, int topSection, boolean sky) {
        this.provider = provider;
        this.chunkX = pos.x();
        this.chunkZ = pos.z();
        this.bottom = bottomSection - 1;
        this.height = topSection - bottomSection + 3;
        this.sky = sky;
        final int sections = 9 * this.height;
        this.traits = new SectionTraits[sections];
        this.solved = new Reads(sections);
        this.sources = new long[sections][];
        this.blockLight = new long[sections][];
        this.skyLight = sky ? new long[sections][] : null;
        this.gates = sky ? new long[sections][] : null;
        this.gateBlocks = sky ? new long[sections][] : null;
        this.skyFrom = sky ? new boolean[sections] : null;
        for (int i = 0; i < 9; i++) {
            this.chunks[i] = this.chunk(i);
            if (this.chunks[i] == null) {
                this.unsupported = true;
                return;
            }
        }
    }

    // The chunk of a column as the engine would see it now, or null if it is not a vanilla one.
    private Chunk chunk(int column) {
        LightSourceView view = this.provider.getChunk(this.chunkX + column % 3 - 1, this.chunkZ + column / 3 - 1);
        if (view != null && view.getClass() == WrapperProtoChunk.class) view = ((WrapperProtoChunk) view).getWrappedChunk();
        return view != null && (view.getClass() == ProtoChunk.class || view.getClass() == WorldChunk.class)
                ? (Chunk) view : null;
    }

    /**
     * Works out the light of the chunk's sources. Returns null if that has to be left to the engines.
     */
    public static OwnLight of(ChunkProvider provider, ChunkPos pos, int bottomSection, int topSection, boolean sky) {
        final OwnLight light = new OwnLight(provider, pos, bottomSection, topSection, sky);
        if (light.unsupported) return null;
        final Scratch scratch = Scratch.borrow(9 * light.height);
        boolean done = false;
        try {
            light.spreadBlock(scratch);
            if (sky && !light.unsupported) light.spreadSky(scratch);
            done = true;
        } catch (RuntimeException e) {
            // Reading while another thread writes can throw.
            if (!light.wasWritten()) throw e;
            return null;
        } finally {
            if (done) scratch.giveBack();
            else scratch.discard();
        }
        return light.unsupported ? null : light;
    }

    public ChunkPos pos() {
        return new ChunkPos(this.chunkX, this.chunkZ);
    }

    // Read once for all the chunks around a section, until it is written.
    private record Cached(SectionTraits traits, int version) {}

    // Block data of sections, with the version and write count each had before it was read.
    private static final class Reads {
        final PalettedContainer<BlockState>[] states;
        final int[] versions;
        final int[] writes;

        @SuppressWarnings("unchecked")
        Reads(int sections) {
            this.states = new PalettedContainer[sections];
            this.versions = new int[sections];
            this.writes = new int[sections];
        }
    }

    // Notes a section in the world's height as read and returns where.
    private Reads read(int index) {
        if (this.solved.states[index] != null) return this.solved;
        final Reads reads = this.continued == null ? this.solved : this.continued;
        if (reads.states[index] == null) {
            final Chunk chunk = this.chunks[index / this.height];
            final PalettedContainer<BlockState> states =
                    chunk.getSection(chunk.sectionCoordToIndex(this.bottom + index % this.height)).getBlockStateContainer();
            reads.states[index] = states;
            reads.writes[index] = ((ContentVersion) states).c2me$writes();
            final int version = ((ContentVersion) states).c2me$version();
            reads.versions[index] = version;
            this.unsupported |= (version & 1) != 0;
        }
        return reads;
    }

    private SectionTraits traits(int index) {
        SectionTraits traits = this.traits[index];
        if (traits == null) {
            if (this.chunks[index / this.height].isOutOfHeightLimit(this.bottom + index % this.height << 4)) {
                traits = SectionTraits.CLEAR;
            } else {
                final Reads reads = this.read(index);
                final PalettedContainer<BlockState> states = reads.states[index];
                final int version = reads.versions[index];
                final CachedTraits holder = (CachedTraits) states;
                if (holder.c2me$lightTraits() instanceof Cached cached && cached.version == version) {
                    traits = cached.traits;
                } else {
                    traits = SectionTraits.of(states);
                    if (((ContentVersion) states).c2me$isUnchanged(version)) holder.c2me$lightTraits(new Cached(traits, version));
                    else this.unsupported = true;
                }
            }
            this.traits[index] = traits;
            this.unsupported |= traits.unsupported;
        }
        return traits;
    }

    // The sky source blocks of a section.
    private long[] sources(int index) {
        long[] set = this.sources[index];
        if (set != null) return set;
        final int column = index / this.height;
        int[] lowest = this.lowest[column];
        if (lowest == null) {
            lowest = this.lowest[column] = new int[256];
            final ChunkSkyLight light = this.chunks[column].getChunkSkyLight();
            this.heights[column] = light;
            this.heightVersions[column] = ((ContentVersion) light).c2me$version();
            this.unsupported |= (this.heightVersions[column] & 1) != 0;
            int min = Integer.MAX_VALUE;
            int max = Integer.MIN_VALUE;
            for (int i = 0; i < 256; i++) {
                lowest[i] = light.get(i & 15, i >> 4);
                min = Math.min(min, lowest[i]);
                max = Math.max(max, lowest[i]);
            }
            this.lowestMin[column] = min;
            this.lowestMax[column] = max;
        }
        final int minY = this.bottom + index % this.height << 4;
        if (this.lowestMax[column] <= minY) set = Sets.ALL;
        else if (this.lowestMin[column] > minY + 15) set = Sets.NONE;
        else {
            set = new long[WORDS];
            for (int i = 0; i < 256; i++) {
                // A column open to the bottom has Integer.MIN_VALUE: compare before subtracting.
                for (int y = lowest[i] <= minY ? 0 : lowest[i] - minY; y < 16; y++) {
                    final int position = y << 8 | i;
                    set[position >>> 6] |= 1L << position;
                }
            }
        }
        this.sources[index] = set;
        return set;
    }

    private void spreadBlock(Scratch scratch) {
        // Emitting blocks of this chunk, by level.
        int highest = 0;
        // Only sections whose palette can emit are read.
        final int[][] found = new int[this.height][];
        final Chunk center = this.chunks[CENTER];
        for (int sy = 0; sy < this.height; sy++) {
            final int y = this.bottom + sy;
            if (center.isOutOfHeightLimit(y << 4)) continue;
            // Also read if nothing in it emits: a block that does may be written later.
            this.read(CENTER * this.height + sy);
            if (!center.getSection(center.sectionCoordToIndex(y)).hasAny(OwnLight::emits)) continue;
            final int[] emitters = found[sy] = this.traits(CENTER * this.height + sy).emitters;
            if (emitters == null) continue;
            for (int emitter : emitters) highest = Math.max(highest, emitter & 15);
        }
        for (int level = highest; level >= 1 && !this.unsupported; level--) {
            this.step(scratch);
            for (int sy = 0; sy < this.height; sy++) {
                if (found[sy] == null) continue;
                for (int emitter : found[sy]) {
                    if ((emitter & 15) == level) scratch.seed(CENTER * this.height + sy, emitter >>> 4);
                }
            }
            this.settle(scratch, level, this.blockLight, null, false, false);
        }
        scratch.clearFront();
    }

    private static boolean emits(BlockState state) {
        return state.getLuminance() != 0;
    }

    private void spreadSky(Scratch scratch) {
        // Level 15: this chunk's source blocks, which the engine writes itself. Sections that only border
        // other sources are left out.
        for (int sy = 0; sy < this.height; sy++) {
            final int index = CENTER * this.height + sy;
            final long[] set = this.sources(index);
            if (set == Sets.NONE || set == Sets.ALL && this.isSurrounded(index)) continue;
            System.arraycopy(set, 0, scratch.front(index), 0, WORDS);
            long words = 0;
            for (int w = 0; w < WORDS; w++) if (set[w] != 0) words |= 1L << w;
            scratch.frontWords[index] = words;
        }
        for (int level = 14; level >= 1 && !this.unsupported && scratch.frontSize != 0; level--) {
            for (int i = 0; i < scratch.frontSize; i++) this.skyFrom[scratch.frontSections[i]] = true;
            this.step(scratch);
            // The engine queues nothing from a source block into another one, so the first step enters none.
            this.settle(scratch, level, this.skyLight, index -> this.sources(index), level < 14, false);
        }
        scratch.clearFront();
    }

    private boolean isSurrounded(int index) {
        final int y = index % this.height;
        for (int neighbor : new int[]{index - 1, index + 1, index - this.height, index + this.height,
                index - 3 * this.height, index + 3 * this.height}) {
            if (neighbor == index - 1 && y == 0 || neighbor == index + 1 && y == this.height - 1) continue;
            if (this.sources(neighbor) != Sets.ALL) return false;
        }
        return true;
    }

    // Moves the frontier one block in every direction into the incoming sets. A set's occupied words are kept
    // beside it, so only those are visited.
    private void step(Scratch scratch) {
        for (int i = 0; i < scratch.frontSize; i++) {
            final int index = scratch.frontSections[i];
            final SectionTraits from = this.traits(index);
            if (from.full == null && from.partial == null) {
                this.moveAll(scratch, index, from, scratch.front[index], scratch.frontWords[index]);
                continue;
            }
            for (int direction = 0; direction < 6; direction++) {
                this.move(scratch, index, from, scratch.front[index], scratch.frontWords[index], direction);
            }
        }
        scratch.clearFront();
    }

    // All six directions at once, for a section without closed faces: what stays in it goes straight to its
    // incoming set, only what leaves it is filtered by the faces it enters.
    private void moveAll(Scratch scratch, int index, SectionTraits from, long[] front, long words) {
        final long[] same = scratch.incoming(index);
        final Moved[] out = scratch.out;
        long reached = 0;
        for (long left = words; left != 0; left &= left - 1) {
            final int w = Long.numberOfTrailingZeros(left);
            final long bits = front[w];
            same[w] |= bits >>> 16 | bits << 16 | bits >>> 1 & ~EAST_EDGE | bits << 1 & ~WEST_EDGE;
            reached |= 1L << w;
            if (w >= 4) {
                same[w - 4] |= bits;
                reached |= 1L << w - 4;
            } else {
                out[0].add(w + 60, bits);
            }
            if (w < 60) {
                same[w + 4] |= bits;
                reached |= 1L << w + 4;
            } else {
                out[1].add(w - 60, bits);
            }
            if ((w & 3) != 0) {
                same[w - 1] |= bits << 48;
                reached |= 1L << w - 1;
            } else {
                out[2].add(w + 3, bits << 48);
            }
            if ((w & 3) != 3) {
                same[w + 1] |= bits >>> 48;
                reached |= 1L << w + 1;
            } else {
                out[3].add(w - 3, bits >>> 48);
            }
            out[4].add(w, bits << 15 & EAST_EDGE);
            out[5].add(w, bits >>> 15 & WEST_EDGE);
        }
        scratch.incomingWords[index] |= reached;
        for (int direction = 0; direction < 6; direction++) {
            if (out[direction].words == 0) continue;
            final int neighbor = this.neighbor(index, direction);
            if (neighbor >= 0) this.arrive(scratch, from, front, words, direction, neighbor, out[direction]);
            else out[direction].clear();
        }
    }

    // The section behind a face of another, or -1 outside the region.
    private int neighbor(int index, int direction) {
        final int y = index % this.height;
        final int column = index / this.height;
        return switch (direction) {
            case 0 -> y == 0 ? -1 : index - 1;
            case 1 -> y == this.height - 1 ? -1 : index + 1;
            case 2 -> column < 3 ? -1 : index - 3 * this.height;
            case 3 -> column >= 6 ? -1 : index + 3 * this.height;
            case 4 -> column % 3 == 0 ? -1 : index - this.height;
            default -> column % 3 == 2 ? -1 : index + this.height;
        };
    }

    private void move(Scratch scratch, int index, SectionTraits from, long[] front, long words, int direction) {
        shift(front, words, from.full == null ? null : from.full[direction], true, direction, scratch.same,
                scratch.across);
        final long same = scratch.same.words;
        final long across = scratch.across.words;
        if (same != 0) this.arrive(scratch, from, front, words, direction, index, scratch.same);
        if (across == 0) return;
        final int neighbor = this.neighbor(index, direction);
        if (neighbor >= 0) this.arrive(scratch, from, front, words, direction, neighbor, scratch.across);
        else scratch.across.clear();
    }

    // Drops the moved blocks whose entry face is closed, adds the rest to the target's incoming set and
    // leaves the moved set empty.
    private void arrive(Scratch scratch, SectionTraits from, long[] front, long words, int direction, int target,
                        Moved moved) {
        final SectionTraits to = this.traits(target);
        final long[] closed = to.full == null ? null : to.full[direction ^ 1];
        if (from.partial != null && to.partial != null) {
            // Two faces closed in part may close the step between them.
            final boolean same = moved == scratch.same;
            shift(front, words, from.partial[direction], false, direction, same ? scratch.partly : scratch.spill,
                    same ? scratch.spill : scratch.partly);
            final long[] entry = to.partial[direction ^ 1];
            for (long left = moved.words; left != 0; left &= left - 1) {
                final int w = Long.numberOfTrailingZeros(left);
                for (long bits = moved.set[w] & scratch.partly.set[w] & entry[w]; bits != 0; bits &= bits - 1) {
                    final int position = w << 6 | Long.numberOfTrailingZeros(bits);
                    if (this.closes(from, to, position, direction)) moved.set[w] &= ~(1L << position);
                }
            }
            scratch.partly.clear();
            scratch.spill.clear();
        }
        long[] incoming = null;
        for (long left = moved.words; left != 0; left &= left - 1) {
            final int w = Long.numberOfTrailingZeros(left);
            final long bits = closed == null ? moved.set[w] : moved.set[w] & ~closed[w];
            moved.set[w] = 0;
            if (bits == 0) continue;
            if (incoming == null) incoming = scratch.incoming(target);
            incoming[w] |= bits;
            scratch.incomingWords[target] |= 1L << w;
        }
        moved.words = 0;
    }

    private boolean closes(SectionTraits from, SectionTraits to, int position, int direction) {
        final Direction side = DIRECTIONS[direction];
        final int x = position & 15;
        final int y = position >> 8;
        final int z = position >> 4 & 15;
        final BlockState source = from.blocks.get(x - side.getOffsetX() & 15, y - side.getOffsetY() & 15,
                z - side.getOffsetZ() & 15);
        final BlockState target = to.blocks.get(x, y, z);
        return VoxelShapes.unionCoversFullCube(ChunkLightProvider.getOpaqueShape(source, side),
                ChunkLightProvider.getOpaqueShape(target, side.getOpposite()));
    }

    // Moves the blocks of a set (those not in mask if exclude, else those in mask) one step, into this section
    // and into the one behind the face in that direction.
    private static void shift(long[] set, long words, long[] mask, boolean exclude, int direction, Moved same,
                              Moved across) {
        for (; words != 0; words &= words - 1) {
            final int w = Long.numberOfTrailingZeros(words);
            long bits = set[w];
            if (mask != null) bits &= exclude ? ~mask[w] : mask[w];
            if (bits == 0) continue;
            switch (direction) {
                case 0 -> {
                    if (w >= 4) same.add(w - 4, bits);
                    else across.add(w + 60, bits);
                }
                case 1 -> {
                    if (w < 60) same.add(w + 4, bits);
                    else across.add(w - 60, bits);
                }
                case 2 -> {
                    same.add(w, bits >>> 16);
                    if ((w & 3) != 0) same.add(w - 1, bits << 48);
                    else across.add(w + 3, bits << 48);
                }
                case 3 -> {
                    same.add(w, bits << 16);
                    if ((w & 3) != 3) same.add(w + 1, bits >>> 48);
                    else across.add(w - 3, bits >>> 48);
                }
                case 4 -> {
                    same.add(w, bits >>> 1 & ~EAST_EDGE);
                    across.add(w, bits << 15 & EAST_EDGE);
                }
                default -> {
                    same.add(w, bits << 1 & ~WEST_EDGE);
                    across.add(w, bits >>> 15 & WEST_EDGE);
                }
            }
        }
    }

    // A set and which of its words are occupied.
    private static final class Moved {
        final long[] set = new long[WORDS];
        long words;

        void add(int word, long bits) {
            if (bits == 0) return;
            this.set[word] |= bits;
            this.words |= 1L << word;
        }

        void clear() {
            for (; this.words != 0; this.words &= this.words - 1) this.set[Long.numberOfTrailingZeros(this.words)] = 0;
        }
    }

    private interface Walls {
        long[] at(int index);
    }

    // Gives the incoming and seeded blocks the level, where they have less, and makes them the next frontier.
    // In a first pass every level already there is higher; a continuation has to compare.
    private void settle(Scratch scratch, int level, long[][] light, Walls walls, boolean gating, boolean compare) {
        for (int i = 0; i < scratch.incomingSize; i++) {
            final int index = scratch.incomingSections[i];
            final long[] incoming = scratch.incoming[index];
            final long[] seeds = scratch.seeds[index];
            final long[] opaque = this.traits(index).opaque;
            final long[] wall = walls == null ? null : walls.at(index);
            final boolean foreign = gating && index / this.height != CENTER;
            long[] planes = light[index];
            long[] front = null;
            long words = scratch.incomingWords[index];
            for (; words != 0; words &= words - 1) {
                final int w = Long.numberOfTrailingZeros(words);
                long bits = incoming[w];
                if (opaque != null) bits &= ~opaque[w];
                if (wall != null) {
                    if (foreign && (bits & wall[w]) != 0) this.gate(index, w, bits & wall[w], level);
                    bits &= ~wall[w];
                }
                if (seeds != null) bits |= seeds[w];
                if (bits == 0) continue;
                if (planes == null) planes = light[index] = new long[4 * WORDS];
                bits &= compare ? ~atLeast(planes, w, level)
                        : ~(planes[w] | planes[WORDS + w] | planes[2 * WORDS + w] | planes[3 * WORDS + w]);
                if (bits == 0) continue;
                for (int p = 0; p < 4; p++) {
                    planes[p * WORDS + w] = planes[p * WORDS + w] & ~bits | ((level >> p & 1) != 0 ? bits : 0);
                }
                if (front == null) front = scratch.front(index);
                front[w] = bits;
                scratch.frontWords[index] |= 1L << w;
            }
        }
        scratch.clearIncoming();
    }

    private void gate(int index, int word, long bits, int level) {
        long[] set = this.gateBlocks[index];
        if (set == null) {
            set = this.gateBlocks[index] = new long[WORDS];
            this.gates[index] = new long[4 * WORDS];
        }
        bits &= ~set[word];
        set[word] |= bits;
        final long[] planes = this.gates[index];
        for (int p = 0; p < 4; p++) {
            if ((level >> p & 1) != 0) planes[p * WORDS + word] |= bits;
        }
    }

    private static long atLeast(long[] planes, int word, int level) {
        long greater = 0;
        long equal = -1L;
        for (int p = 3; p >= 0; p--) {
            final long plane = planes[p * WORDS + word];
            if ((level >> p & 1) == 0) {
                greater |= equal & plane;
                equal &= ~plane;
            } else {
                equal &= plane;
            }
        }
        return greater | equal;
    }

    private long sectionPos(int index) {
        final int column = index / this.height;
        return ChunkSectionPos.asLong(this.chunkX + column % 3 - 1, this.bottom + index % this.height,
                this.chunkZ + column / 3 - 1);
    }

    // Whether what the chunks around hold now would still give this light: everything that was read is there, and
    // nothing was written where the light or a source of this chunk is, or next to it. Writes into this chunk
    // always count. Source heights only matter to sky light.
    private boolean isCurrent(long[][] light) {
        final boolean sky = light == this.skyLight;
        for (int column = 0; column < 9; column++) {
            final Chunk chunk = this.chunk(column);
            final ChunkSkyLight heights = sky ? this.heights[column] : null;
            if (heights != null && (chunk == null || chunk.getChunkSkyLight() != heights
                    || !this.areHeightsCurrent(light, column))) return false;
            for (int y = 0; y < this.height; y++) {
                if (!this.isSectionCurrent(light, this.solved, chunk, column, y)) return false;
                if (sky && this.continued != null && !this.isSectionCurrent(light, this.continued, chunk, column, y)) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean isSectionCurrent(long[][] light, Reads reads, Chunk chunk, int column, int y) {
        final int index = column * this.height + y;
        final PalettedContainer<BlockState> states = reads.states[index];
        if (states == null) return true;
        if (chunk == null
                || chunk.getSection(chunk.sectionCoordToIndex(this.bottom + y)).getBlockStateContainer() != states) {
            return false;
        }
        final ContentVersion counted = (ContentVersion) states;
        final int before = reads.versions[index];
        if (counted.c2me$isUnchanged(before)) return true;
        final int now = counted.c2me$version();
        if ((now & 1) != 0) return false;
        long cells = ((CachedTraits) states).c2me$changedCells(before);
        if (cells != 0 && column == CENTER) return false;
        for (; cells != 0; cells &= cells - 1) {
            final int cell = Long.numberOfTrailingZeros(cells);
            final int x = column % 3 * 16 + (cell & 3) * 4;
            final int blockY = (this.bottom + y << 4) + (cell >>> 4) * 4;
            final int z = column / 3 * 16 + (cell >>> 2 & 3) * 4;
            if (this.reaches(light, x - 1, blockY - 1, z - 1, x + 4, blockY + 4, z + 4)) return false;
        }
        // A write during all this may have changed cells that were not seen.
        return counted.c2me$isUnchanged(now);
    }

    private boolean areHeightsCurrent(long[][] light, int column) {
        final ChunkSkyLight heights = this.heights[column];
        final ContentVersion counted = (ContentVersion) heights;
        if (counted.c2me$isUnchanged(this.heightVersions[column])) return true;
        final int version = counted.c2me$version();
        final int[] used = this.lowest[column];
        for (int i = 0; i < 256; i++) {
            final int now = heights.get(i & 15, i >> 4);
            final int before = used[i];
            if (now == before) continue;
            // Sky light only depends on sources, block light not on their heights at all.
            if (light != this.skyLight) return true;
            if (column == CENTER) return false;
            final int x = column % 3 * 16 + (i & 15);
            final int z = column / 3 * 16 + (i >> 4);
            final int top = this.bottom + this.height << 4;
            final int low = Math.max(Math.min(before, now), this.bottom << 4);
            final int high = Math.min(Math.max(before, now), top);
            if (low <= high && this.reaches(light, x - 1, low - 1, z - 1, x + 1, high, z + 1)) return false;
        }
        return counted.c2me$isUnchanged(version);
    }

    // Whether the light, or for sky light a source of this chunk, is anywhere in a box. x and z from the west
    // and north neighbors' edges.
    private boolean reaches(long[][] light, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        minX = Math.max(minX, 0);
        minZ = Math.max(minZ, 0);
        maxX = Math.min(maxX, 47);
        maxZ = Math.min(maxZ, 47);
        for (int y = Math.max(minY, this.bottom << 4); y <= Math.min(maxY, (this.bottom + this.height << 4) - 1); y++) {
            final int section = (y >> 4) - this.bottom;
            for (int z = minZ; z <= maxZ; z++) {
                for (int chunkX = minX >> 4; chunkX <= maxX >> 4; chunkX++) {
                    final int from = Math.max(minX - chunkX * 16, 0);
                    final int to = Math.min(maxX - chunkX * 16, 15);
                    final long[] planes = light[(chunkX + 3 * (z >> 4)) * this.height + section];
                    final int row = (y & 15) << 8 | (z & 15) << 4;
                    if (planes != null) {
                        final int word = row >>> 6;
                        final long any = planes[word] | planes[WORDS + word] | planes[2 * WORDS + word]
                                | planes[3 * WORDS + word];
                        if ((any >>> (row & 63) & (0xFFFFL >>> (15 - to + from)) << from) != 0) return true;
                    }
                    if (light == this.skyLight && chunkX == 1 && z >> 4 == 1) {
                        final int[] sources = this.lowest[CENTER];
                        for (int x = from; sources != null && x <= to; x++) {
                            if (y >= sources[(z & 15) << 4 | x]) return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    // Only for the submitting thread, before the light is handed over.
    private boolean wasWritten() {
        for (int column = 0; column < 9; column++) {
            if (this.heights[column] != null
                    && !((ContentVersion) this.heights[column]).c2me$isUnchanged(this.heightVersions[column])) return true;
        }
        for (int index = 0; index < this.solved.states.length; index++) {
            if (this.solved.states[index] != null
                    && ((ContentVersion) this.solved.states[index]).c2me$writes() != this.solved.writes[index]) return true;
        }
        return false;
    }

    // Light computed apart from what the engine holds is only the same as the engine's if that is complete.
    private boolean isSpreadAround(Engine engine) {
        for (int i = 0; i < 9; i++) {
            if (engine.c2me$isSuspect(ChunkSectionPos.withZeroY(this.chunkX + i % 3 - 1, this.chunkZ + i / 3 - 1))) return false;
        }
        return true;
    }

    /**
     * Raises the block engine's light to this, or returns false having changed nothing.
     */
    public boolean mergeBlock(Engine engine) {
        if (!this.isCurrent(this.blockLight) || !this.isSpreadAround(engine)) return false;
        for (int index = 0; index < this.blockLight.length; index++) {
            if (this.blockLight[index] != null && !isZero(this.blockLight[index])
                    && !engine.c2me$hasLayer(this.sectionPos(index))) return false;
        }
        this.write(engine, this.blockLight);
        return true;
    }

    /**
     * Raises the sky engine's light to this, or returns false having changed nothing.
     */
    public boolean mergeSky(Engine engine) {
        if (!this.sky || !this.isCurrent(this.skyLight) || !this.isSpreadAround(engine)) return false;
        final long column = ChunkSectionPos.withZeroY(this.chunkX, this.chunkZ);
        if (!engine.c2me$isColumnLit(column)) return false;
        // Vanilla carries light into a neighbor column below missing sections in a way of its own.
        for (int i = 0; i < 9; i++) {
            // Waves stop at the sources of a lit column, which then have to be in the engine or on their way.
            if (engine.c2me$isLitWithoutSources(
                    ChunkSectionPos.withZeroY(this.chunkX + i % 3 - 1, this.chunkZ + i / 3 - 1))) return false;
            boolean missing = false;
            for (int y = 0; y < this.height; y++) {
                if (!engine.c2me$hasLayer(this.sectionPos(i * this.height + y))) missing = true;
                else if (missing) return false;
            }
        }
        this.continueThroughUnlit(engine);
        // Again: the continuation read further.
        if (this.unsupported || !this.isCurrent(this.skyLight)) return false;
        for (int index = 0; index < this.skyLight.length; index++) {
            final boolean used = this.skyFrom[index] || this.skyLight[index] != null && !isZero(this.skyLight[index]);
            if (used && !engine.c2me$hasLayer(this.sectionPos(index))) return false;
        }
        this.write(engine, this.skyLight);
        return true;
    }

    private void continueThroughUnlit(Engine engine) {
        final boolean[] lit = new boolean[9];
        for (int i = 0; i < 9; i++) {
            lit[i] = i == CENTER || engine.c2me$isColumnLit(
                    ChunkSectionPos.withZeroY(this.chunkX + i % 3 - 1, this.chunkZ + i / 3 - 1));
        }
        boolean any = false;
        for (int index = 0; index < this.gates.length && !any; index++) {
            any = this.gates[index] != null && !lit[index / this.height];
        }
        if (!any) return;

        this.continued = new Reads(9 * this.height);
        final Scratch scratch = Scratch.borrow(9 * this.height);
        boolean done = false;
        try {
            final Walls walls = index -> lit[index / this.height] ? this.sources(index) : null;
            for (int level = 14; level >= 1 && !this.unsupported; level--) {
                for (int i = 0; i < scratch.frontSize; i++) this.skyFrom[scratch.frontSections[i]] = true;
                this.step(scratch);
                for (int index = 0; index < this.gates.length; index++) {
                    if (this.gates[index] == null || lit[index / this.height]) continue;
                    final long[] seeds = scratch.seeds(index);
                    final long[] planes = this.gates[index];
                    for (int w = 0; w < WORDS; w++) {
                        seeds[w] = exactly(planes, w, level) & this.gateBlocks[index][w];
                        if (seeds[w] != 0) scratch.incomingWords[index] |= 1L << w;
                    }
                }
                this.settle(scratch, level, this.skyLight, walls, false, true);
            }
            done = true;
        } finally {
            if (done) scratch.giveBack();
            else scratch.discard();
        }
    }

    private static long exactly(long[] planes, int word, int level) {
        long bits = -1L;
        for (int p = 0; p < 4; p++) {
            bits &= (level >> p & 1) != 0 ? planes[p * WORDS + word] : ~planes[p * WORDS + word];
        }
        return bits;
    }

    private static boolean isZero(long[] planes) {
        for (long word : planes) if (word != 0) return false;
        return true;
    }

    private void write(Engine engine, long[][] light) {
        for (int index = 0; index < light.length; index++) {
            if (light[index] != null && !isZero(light[index])) engine.c2me$raise(this.sectionPos(index), light[index]);
        }
    }

    private static final class Sets {
        static final long[] NONE = new long[WORDS];
        static final long[] ALL = new long[WORDS];

        static {
            Arrays.fill(ALL, -1L);
        }
    }

    // Working sets of one spread, kept by each thread.
    private static final class Scratch {
        private static final ThreadLocal<Scratch> THREAD = ThreadLocal.withInitial(Scratch::new);

        long[][] front = new long[0][];
        long[] frontWords = new long[0];
        long[] incomingWords = new long[0];
        long[][] incoming = new long[0][];
        long[][] seeds = new long[0][];
        int[] frontSections = new int[0];
        int[] incomingSections = new int[0];
        int frontSize;
        int incomingSize;
        final Moved same = new Moved();
        final Moved across = new Moved();
        final Moved partly = new Moved();
        final Moved spill = new Moved();
        final Moved[] out = {new Moved(), new Moved(), new Moved(), new Moved(), new Moved(), new Moved()};
        private final java.util.ArrayList<long[]> spare = new java.util.ArrayList<>();
        private boolean borrowed;

        // The thread's sets, or new ones for a spread started from within another.
        static Scratch borrow(int sections) {
            Scratch scratch = THREAD.get();
            if (scratch.borrowed) scratch = new Scratch();
            scratch.borrowed = true;
            if (scratch.front.length < sections) {
                scratch.front = new long[sections][];
                scratch.frontWords = new long[sections];
                scratch.incomingWords = new long[sections];
                scratch.incoming = new long[sections][];
                scratch.seeds = new long[sections][];
                scratch.frontSections = new int[sections];
                scratch.incomingSections = new int[sections];
            }
            return scratch;
        }

        private long[] take() {
            final int size = this.spare.size();
            return size == 0 ? new long[WORDS] : this.spare.remove(size - 1);
        }

        // A set whose words outside the given ones are already empty.
        private void give(long[] set, long words) {
            for (; words != 0; words &= words - 1) set[Long.numberOfTrailingZeros(words)] = 0;
            this.spare.add(set);
        }

        long[] front(int index) {
            long[] set = this.front[index];
            if (set == null) {
                set = this.front[index] = this.take();
                this.frontSections[this.frontSize++] = index;
            }
            return set;
        }

        long[] incoming(int index) {
            long[] set = this.incoming[index];
            if (set == null) {
                set = this.incoming[index] = this.take();
                this.incomingSections[this.incomingSize++] = index;
            }
            return set;
        }

        long[] seeds(int index) {
            this.incoming(index);
            long[] set = this.seeds[index];
            if (set == null) set = this.seeds[index] = this.take();
            return set;
        }

        void seed(int index, int position) {
            this.seeds(index)[position >>> 6] |= 1L << position;
            this.incomingWords[index] |= 1L << (position >>> 6);
        }

        void clearFront() {
            for (int i = 0; i < this.frontSize; i++) {
                final int index = this.frontSections[i];
                this.give(this.front[index], this.frontWords[index]);
                this.front[index] = null;
                this.frontWords[index] = 0;
            }
            this.frontSize = 0;
        }

        void clearIncoming() {
            for (int i = 0; i < this.incomingSize; i++) {
                final int index = this.incomingSections[i];
                this.give(this.incoming[index], this.incomingWords[index]);
                this.incoming[index] = null;
                if (this.seeds[index] != null) {
                    this.give(this.seeds[index], this.incomingWords[index]);
                    this.seeds[index] = null;
                }
                this.incomingWords[index] = 0;
            }
            this.incomingSize = 0;
        }

        void giveBack() {
            this.clearFront();
            this.clearIncoming();
            this.borrowed = false;
        }

        // After a throw the sets may hold anything.
        void discard() {
            if (THREAD.get() == this) THREAD.remove();
        }
    }
}
