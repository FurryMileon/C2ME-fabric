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

package com.ishland.c2me.opts.worldgen.general.common.fiddle;

import com.ishland.c2me.base.common.theinterface.INativeBiomeView;
import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.opts.worldgen.general.mixin.fiddle.BiomeAccessInvoker;
import com.ishland.c2me.opts.worldgen.general.mixin.fiddle.ChunkBiomeSupplierAccess;
import com.ishland.c2me.opts.worldgen.general.mixin.region.BlockPaletteAccess;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.collection.Int2ObjectBiMap;
import net.minecraft.util.collection.PackedIntegerArray;
import net.minecraft.util.collection.PaletteStorage;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.BiomeAccess;
import net.minecraft.world.biome.source.BiomeSupplier;
import net.minecraft.world.biome.source.ChunkBiomeSupplier;
import net.minecraft.world.chunk.ArrayPalette;
import net.minecraft.world.chunk.BiMapPalette;
import net.minecraft.world.chunk.Palette;
import net.minecraft.world.chunk.PaletteProvider;
import net.minecraft.world.chunk.PaletteResizeListener;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.ReadableContainer;
import net.minecraft.world.chunk.SingularPalette;
import net.minecraft.world.gen.GenerationBiomeView;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Block-resolution biomes of one chunk, equal to what GenerationBiomeView builds, including palette order.
 * Lives as long as its view. The view's noise biomes are numbered so that uniform regions are found with
 * bit masks, sections are filled as bytes and packed once, and jitter is only hashed for cells that need it.
 */
public final class BiomeUpscale {
    public static final boolean PLAIN = WorldgenMixins.unmodified(PalettedContainer.class, "get", "setUnsafe", "setInternal",
            "onResize", "fillUnsafe", "recreate")
            & WorldgenMixins.privateStorage(GenerationBiomeView.class, double[].class)
            & WorldgenMixins.unmodified(PaletteProvider.class, PackedIntegerArray.class,
            ArrayPalette.class, BiMapPalette.class, Int2ObjectBiMap.class, SingularPalette.class,
            ChunkBiomeSupplier.class, RegistryEntry.Reference.class)
            & WorldgenMixins.unmodified(BiomeAccess.class, "mixSeed1", "mixSeed2", "latticePointJitter");
    private static final VarHandle BYTES_AS_LONG = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);
    private static final VarHandle BYTES_AS_INT = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.LITTLE_ENDIAN);
    private static final VarHandle BYTES_AS_SHORT = MethodHandles.byteArrayViewVarHandle(short[].class, ByteOrder.LITTLE_ENDIAN);
    private static final int ID = 63;
    // Four noise layers plus a neighbour on each side, just like the horizontal axes.
    private static final int STRIDE = 6;
    public static final int JITTER_COUNT = 3 * 6 * 6 * STRIDE;

    private final RegistryEntry<Biome>[] biomes;
    private final double[] jitters;
    private final int height;
    private final int baseX;
    private final int baseY;
    private final int baseZ;
    private final long seed;
    private final INativeBiomeView kernel;
    private final byte[] cells; // per noise cell: index into table
    private final boolean[] jittered = new boolean[6 * 6 * STRIDE];
    private final long[] layers; // per noise y: set of table indices
    @SuppressWarnings("unchecked")
    private final RegistryEntry<Biome>[] table = new RegistryEntry[ID + 1];
    private final int[] paletteIds = new int[ID + 1];
    private int count;
    private RegistryEntry<Biome> last;
    private int lastId;
    private boolean usable = true;
    private byte[] section;

    public BiomeUpscale(RegistryEntry<Biome>[] biomes, double[] jitters, int height,
                        int baseX, int baseY, int baseZ, long seed, INativeBiomeView kernel) {
        this.biomes = biomes;
        this.jitters = jitters;
        this.height = height;
        this.baseX = baseX;
        this.baseY = baseY;
        this.baseZ = baseZ;
        this.seed = seed;
        this.kernel = kernel;
        this.cells = new byte[36 * height];
        this.layers = new long[height];
    }

    /** A view may be generated again with a different supplier. Keep vanilla's x,z,y order for arbitrary lookups. */
    public void read(BiomeSupplier lookup) {
        if (!(lookup instanceof NeighborBiomes neighbors)) {
            this.readCells(lookup, 0, 6, 0, 6);
            return;
        }
        final int chunkX = (this.baseX + 1) >> 2;
        final int chunkZ = (this.baseZ + 1) >> 2;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                final BiomeSupplier source = neighbors.chunks().get(chunkX + dx, chunkZ + dz);
                // Noise columns 1..4 belong to this chunk, 0 and 5 to the neighbours.
                this.readChunk(source, dx < 0 ? 0 : dx == 0 ? 1 : 5, dx == 0 ? 4 : 1,
                        dz < 0 ? 0 : dz == 0 ? 1 : 5, dz == 0 ? 4 : 1);
            }
        }
    }

    private void readChunk(BiomeSupplier source, int minX, int sizeX, int minZ, int sizeZ) {
        final int height = this.height;
        if (source.getClass() == ChunkBiomeSupplier.class) {
            final ChunkBiomeSupplierAccess access = (ChunkBiomeSupplierAccess) source;
            final ReadableContainer<RegistryEntry<Biome>>[] sections = access.c2me$sections();
            if (access.c2me$height() == height - 2 && sections.length * 4 == height - 2
                    && access.c2me$baseY() == this.baseY + 1) {
                for (int s = 0; s < sections.length; s++) {
                    this.readSection(sections[s], 1 + s * 4, minX, sizeX, minZ, sizeZ);
                }
                // The view reaches one cell below and above the world, where the source clamps.
                for (int x = minX; x < minX + sizeX; x++) {
                    for (int z = minZ; z < minZ + sizeZ; z++) {
                        final int column = (x * 6 + z) * height;
                        this.put(column, 0, this.biomes[column + 1]);
                        this.put(column + height - 1, height - 1, this.biomes[column + height - 2]);
                    }
                }
                return;
            }
        }
        this.readCells(source, minX, sizeX, minZ, sizeZ);
    }

    private void readCells(BiomeSupplier source, int minX, int sizeX, int minZ, int sizeZ) {
        final int height = this.height;
        for (int x = minX; x < minX + sizeX; x++) {
            for (int z = minZ; z < minZ + sizeZ; z++) {
                for (int y = 0; y < height; y++) {
                    this.put((x * 6 + z) * height + y, y,
                            source.getBiomeForNoiseGen(this.baseX + x, this.baseY + y, this.baseZ + z));
                }
            }
        }
    }

    private void readSection(ReadableContainer<RegistryEntry<Biome>> container, int y,
                             int minX, int sizeX, int minZ, int sizeZ) {
        Palette<RegistryEntry<Biome>> palette = null;
        PaletteStorage storage = null;
        RegistryEntry<Biome> single = null;
        if (container.getClass() == PalettedContainer.class) {
            final BlockPaletteAccess access = (BlockPaletteAccess) container;
            final var data = access.c2me$blockData();
            @SuppressWarnings("unchecked")
            final Palette<RegistryEntry<Biome>> entries = (Palette<RegistryEntry<Biome>>) data.palette();
            if (entries.getClass() == SingularPalette.class) {
                single = entries.get(0);
            } else if (access.c2me$blockStrategy().getSideLength() == 4) {
                palette = entries;
                storage = data.storage();
            }
        }
        final int id = single != null ? this.id(single) : -1;
        if (id >= 0) {
            for (int cy = 0; cy < 4; cy++) this.layers[y + cy] |= 1L << id;
        }
        for (int x = minX; x < minX + sizeX; x++) {
            final int sourceX = (this.baseX + x) & 3;
            for (int z = minZ; z < minZ + sizeZ; z++) {
                final int sourceZ = (this.baseZ + z) & 3;
                final int column = (x * 6 + z) * this.height + y;
                if (single != null) {
                    Arrays.fill(this.biomes, column, column + 4, single);
                    if (id >= 0) Arrays.fill(this.cells, column, column + 4, (byte) id);
                    continue;
                }
                for (int cy = 0; cy < 4; cy++) {
                    this.put(column + cy, y + cy, storage != null
                            ? palette.get(storage.get((cy << 2 | sourceZ) << 2 | sourceX))
                            : container.get(sourceX, cy, sourceZ));
                }
            }
        }
    }

    private void put(int index, int y, RegistryEntry<Biome> biome) {
        this.biomes[index] = biome;
        final int id = this.id(biome);
        if (id >= 0) {
            this.cells[index] = (byte) id;
            this.layers[y] |= 1L << id;
        }
    }

    private int id(RegistryEntry<Biome> biome) {
        if (biome == null) {
            this.usable = false;
            return -1;
        }
        if (biome == this.last) return this.lastId;
        int id = 0;
        while (id < this.count && this.table[id] != biome) id++;
        if (id == this.count) {
            // Vanilla compares entries with equals, which is identity only for references.
            if (id > ID || biome.getClass() != RegistryEntry.Reference.class) {
                this.usable = false;
                return -1;
            }
            this.table[this.count++] = biome;
        }
        this.last = biome;
        return this.lastId = id;
    }

    /** The section at these block coordinates, or null to leave it to vanilla. */
    public PalettedContainer<RegistryEntry<Biome>> section(ReadableContainer<RegistryEntry<Biome>> template,
                                                         int west, int bottom, int north) {
        final int first = (bottom >> 2) - this.baseY;
        if (!this.usable || template.getClass() != PalettedContainer.class || ((west | bottom | north) & 15) != 0
                || (west >> 2) - this.baseX != 1 || (north >> 2) - this.baseZ != 1
                || first < 1 || first + 4 >= this.height) {
            return null;
        }
        long present = 0;
        for (int y = first - 1; y <= first + 4; y++) present |= this.layers[y];
        final int biomeCount = Long.bitCount(present);
        final int initial = this.cells[7 * this.height + first];
        final PalettedContainer<RegistryEntry<Biome>> out = (PalettedContainer<RegistryEntry<Biome>>)
                template.recreate(this.table[initial], MathHelper.ceilLog2(biomeCount));
        if (biomeCount == 1) return out;

        final BlockPaletteAccess access = (BlockPaletteAccess) out;
        final var data = access.c2me$blockData();
        if (access.c2me$blockStrategy().getSideLength() != 16 || data.storage().getClass() != PackedIntegerArray.class
                || (data.palette().getClass() != ArrayPalette.class && data.palette().getClass() != BiMapPalette.class)) {
            return null;
        }
        @SuppressWarnings("unchecked")
        final Palette<RegistryEntry<Biome>> palette = (Palette<RegistryEntry<Biome>>) data.palette();
        this.fill(palette, out, first, initial);
        pack(this.section, data.storage().getData(), data.storage().getElementBits());
        return out;
    }

    // Visit order is vanilla's, so the palette assigns the same ids. It was sized for every biome
    // the section can see and cannot resize.
    private void fill(Palette<RegistryEntry<Biome>> palette, PaletteResizeListener<RegistryEntry<Biome>> owner,
                      int first, int initial) {
        if (this.section == null) this.section = new byte[4096];
        final byte[] out = this.section;
        final int[] ids = this.paletteIds;
        Arrays.fill(ids, -1);
        Arrays.fill(this.jittered, false);
        ids[initial] = 0;
        final int height = this.height;
        final int xStride = 6 * height;
        final byte[] cells = this.cells;

        for (int qx = 0; qx < 5; qx++) {
            final int minX = Math.max(qx * 4 - 2, 0);
            final int maxX = Math.min(qx * 4 + 2, 16);
            for (int qz = 0; qz < 5; qz++) {
                final int minZ = Math.max(qz * 4 - 2, 0);
                final int maxZ = Math.min(qz * 4 + 2, 16);
                for (int qy = 0; qy < 5; qy++) {
                    final int minY = Math.max(qy * 4 - 2, 0);
                    final int maxY = Math.min(qy * 4 + 2, 16);
                    final int cellY = first - 1 + qy;
                    final int base = (qx * 6 + qz) * height + cellY;
                    final int id = cells[base];
                    if (id == cells[base + 1] && id == cells[base + height]
                            && id == cells[base + height + 1] && id == cells[base + xStride]
                            && id == cells[base + xStride + 1] && id == cells[base + xStride + height]
                            && id == cells[base + xStride + height + 1]) {
                        // Rows along x are two or four blocks wide.
                        final int value = this.paletteId(palette, owner, id) * 0x01010101;
                        for (int y = minY; y < maxY; y++) {
                            for (int z = minZ; z < maxZ; z++) {
                                final int row = y << 8 | z << 4 | minX;
                                if (maxX - minX == 4) BYTES_AS_INT.set(out, row, value);
                                else BYTES_AS_SHORT.set(out, row, (short) value);
                            }
                        }
                        continue;
                    }
                    // The biome table spans the view. Jitter coordinates are local to this section;
                    // the Java and native kernels only read these eight corners before we move on.
                    final int jitterBase = (qx * 6 + qz) * STRIDE + qy;
                    long known = 0; // palette id of each corner's biome, 0xFF while it has none
                    for (int corner = 0; corner < 8; corner++) {
                        final int dy = (corner >> 1) & 1;
                        final int index = jitterBase + (corner >> 2) * (6 * STRIDE) + (corner & 1) * STRIDE + dy;
                        if (!this.jittered[index]) {
                            this.jitter(index, qx + (corner >> 2), cellY + dy, qz + (corner & 1));
                            this.jittered[index] = true;
                        }
                        final int local = cells[base + (corner >> 2) * xStride + dy + (corner & 1) * height];
                        known |= (long) (ids[local] & 0xFF) << (corner * 8);
                    }
                    final double dy = ((minY - 2) & 3) * 0.25;
                    // The kernel cannot hand out ids in vanilla's order; the loop below redoes such a cell.
                    if (this.kernel != null && this.kernel.c2me$fiddleCell(this.jitters, jitterBase, STRIDE, out,
                            minY << 8 | minZ << 4 | minX, known, ((minX - 2) & 3) * 0.25, dy, ((minZ - 2) & 3) * 0.25,
                            maxX - minX, maxY - minY, maxZ - minZ)) {
                        continue;
                    }
                    for (int x = minX; x < maxX; x++) {
                        final double dx = ((x - 2) & 3) * 0.25;
                        for (int z = minZ; z < maxZ; z++) {
                            int winners = CachedBiomeFiddle.nearestColumn(this.jitters, jitterBase, STRIDE, dx, dy,
                                    ((z - 2) & 3) * 0.25, maxY - minY == 4);
                            for (int y = minY; y < maxY; y++) {
                                final int corner = winners & 7;
                                out[y << 8 | z << 4 | x] = (byte) this.paletteId(palette, owner,
                                        cells[base + (corner >> 2) * xStride + ((corner >> 1) & 1) + (corner & 1) * height]);
                                winners >>>= 3;
                            }
                        }
                    }
                }
            }
        }
    }

    private int paletteId(Palette<RegistryEntry<Biome>> palette, PaletteResizeListener<RegistryEntry<Biome>> owner, int id) {
        int result = this.paletteIds[id];
        if (result < 0) this.paletteIds[id] = result = palette.index(this.table[id], owner);
        return result;
    }

    /** Vanilla may also query a single point, independent of the section currently being filled. */
    public double distance(int cell, double dx, double dy, double dz) {
        int column = cell / this.height;
        long mixed = BiomeAccessInvoker.c2me$mixSeed1(this.seed, this.baseX + column / 6,
                this.baseY + cell % this.height, this.baseZ + column % 6);
        dx += BiomeAccessInvoker.c2me$latticePointJitter(mixed);
        mixed = BiomeAccessInvoker.c2me$mixSeed2(this.seed, mixed);
        dy += BiomeAccessInvoker.c2me$latticePointJitter(mixed);
        mixed = BiomeAccessInvoker.c2me$mixSeed2(this.seed, mixed);
        dz += BiomeAccessInvoker.c2me$latticePointJitter(mixed);
        return MathHelper.square(dx) + MathHelper.square(dy) + MathHelper.square(dz);
    }

    private void jitter(int index, int x, int y, int z) {
        long mixed = BiomeAccessInvoker.c2me$mixSeed1(this.seed, this.baseX + x, this.baseY + y, this.baseZ + z);
        this.jitters[3 * index] = BiomeAccessInvoker.c2me$latticePointJitter(mixed);
        mixed = BiomeAccessInvoker.c2me$mixSeed2(this.seed, mixed);
        this.jitters[3 * index + 1] = BiomeAccessInvoker.c2me$latticePointJitter(mixed);
        mixed = BiomeAccessInvoker.c2me$mixSeed2(this.seed, mixed);
        this.jitters[3 * index + 2] = BiomeAccessInvoker.c2me$latticePointJitter(mixed);
    }

    // Same layout as PackedIntegerArray: entries do not cross words, the lowest index is in the low bits.
    private static void pack(byte[] values, long[] words, int bits) {
        if (bits == 1 || bits == 2 || bits == 4) {
            final long pairs = 0x0001000100010001L * ((1L << 2 * bits) - 1);
            final long quads = 0x0000000100000001L * ((1L << 4 * bits) - 1);
            final long octet = (1L << 8 * bits) - 1;
            int cursor = 0;
            for (int i = 0; i < words.length; i++) {
                long word = 0;
                for (int shift = 0; shift < 64; shift += 8 * bits, cursor += 8) {
                    long v = (long) BYTES_AS_LONG.get(values, cursor);
                    v = (v | v >>> (8 - bits)) & pairs;
                    v = (v | v >>> (16 - 2 * bits)) & quads;
                    v = (v | v >>> (32 - 4 * bits)) & octet;
                    word |= v << shift;
                }
                words[i] = word;
            }
            return;
        }
        final int perWord = 64 / bits;
        for (int i = 0, cursor = 0; i < words.length; i++) {
            long word = 0;
            for (int end = Math.min(cursor + perWord, 4096), shift = 0; cursor < end; shift += bits) {
                word |= (long) values[cursor++] << shift;
            }
            words[i] = word;
        }
    }
}
