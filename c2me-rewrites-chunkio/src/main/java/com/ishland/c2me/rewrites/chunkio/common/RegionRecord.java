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

package com.ishland.c2me.rewrites.chunkio.common;

import com.ibm.asyncutil.util.Either;
import com.ishland.c2me.base.common.RegionDeflater;
import com.ishland.c2me.base.common.structs.RawByteArrayOutputStream;
import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.rewrites.chunkio.ModuleEntryPoint;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.world.storage.ChunkCompressionFormat;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;

/** Builds one region file record: length, format id, compressed NBT. The NBT is completed in memory first. */
final class RegionRecord {
    // [VanillaCopy] RegionFile.ChunkBuffer
    private static final int HEADER = 5;
    // Vanilla's buffer size. zlib-ng takes longer when handed a whole record at once.
    private static final int SLICE = 8192;
    private static final boolean PLAIN = WorldgenMixins.unmodified(ChunkCompressionFormat.class);
    private static final ThreadLocal<ChunkNbtOutput> NBT = ThreadLocal.withInitial(ChunkNbtOutput::new);
    private static volatile boolean reportedNative;

    static ByteBuffer encode(ChunkCompressionFormat format, Either<NbtCompound, byte[]> value) throws IOException {
        if (value.right().isPresent()) {
            byte[] data = value.right().get();
            return compress(format, data, data.length);
        }
        ChunkNbtOutput nbt = output();
        try {
            byte[] data = nbt.writeCompound(value.left().get());
            return compress(format, data, nbt.length());
        } finally {
            nbt.trim();
        }
    }

    static byte[] toBytes(NbtCompound compound) throws IOException {
        ChunkNbtOutput nbt = output();
        try {
            byte[] data = nbt.writeCompound(compound);
            return Arrays.copyOf(data, nbt.length());
        } finally {
            nbt.trim();
        }
    }

    private static ChunkNbtOutput output() {
        ChunkNbtOutput nbt = NBT.get();
        // An element that saves another chunk from inside its writer must not reuse the array.
        return nbt.busy ? new ChunkNbtOutput() : nbt;
    }

    private static ByteBuffer compress(ChunkCompressionFormat format, byte[] data, int length) throws IOException {
        ByteBuffer record = null;
        if (ModuleEntryPoint.nativeDeflate && format == ChunkCompressionFormat.DEFLATE && PLAIN) {
            record = nativeZlib(data, length);
        }
        if (record == null) {
            RawByteArrayOutputStream out = new RawByteArrayOutputStream(8096);
            out.write(new byte[HEADER]);
            try (OutputStream stream = format.wrap(out)) {
                for (int off = 0; off < length; off += SLICE) {
                    stream.write(data, off, Math.min(SLICE, length - off));
                }
            }
            record = out.asByteBuffer();
        }
        record.putInt(0, record.limit() - HEADER + 1);
        record.put(4, (byte) format.getId());
        return record;
    }

    private static ByteBuffer nativeZlib(byte[] data, int length) {
        var provider = RegionDeflater.provider;
        if (provider == null || length > RegionDeflater.MAX_INPUT) return null;
        try (RegionDeflater lease = provider.get()) {
            if (lease == null) return null;
            System.arraycopy(data, 0, lease.buffer, 0, length);
            int n = lease.compress(length);
            if (n <= 0) return null;
            if (!reportedNative) {
                reportedNative = true;
                LoggerFactory.getLogger("C2ME").info("Compressing saved chunks with the native library");
            }
            byte[] record = new byte[HEADER + n];
            System.arraycopy(lease.buffer, 0, record, HEADER, n);
            return ByteBuffer.wrap(record);
        }
    }
}
