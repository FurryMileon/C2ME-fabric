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

import com.ishland.c2me.base.common.structs.PackedTicks;
import com.ishland.c2me.base.common.util.WorldgenMixins;
import com.ishland.c2me.base.mixin.access.INbtList;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtLongArray;
import net.minecraft.nbt.NbtString;
import net.minecraft.util.DelegatingDataOutput;
import org.slf4j.LoggerFactory;

import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UTFDataFormatException;
import java.io.UncheckedIOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.BiConsumer;

/**
 * Writes one compound into a growing array, with the bytes NbtIo.writeCompound produces.
 * Vanilla compounds and lists are walked here; other elements write themselves through DataOutput.
 */
final class ChunkNbtOutput extends OutputStream implements DataOutput {
    // NbtIo writes through a wrapper nested in it, whose behaviour is replaced as well.
    private static final boolean PLAIN = WorldgenMixins.unmodified(NbtIo.class.getNestMembers())
            & WorldgenMixins.unmodified(DelegatingDataOutput.class)
            & WorldgenMixins.unmodified(NbtCompound.class, "write", "forEach", "getSize", "contains")
            & WorldgenMixins.unmodified(NbtList.class, "write", "get", "size", "getValueType",
            "isConvertedEntry", "wrapIfNeeded", "convertToCompound")
            & WorldgenMixins.unmodified(NbtString.class, "write", "value")
            & WorldgenMixins.unmodified(NbtLongArray.class, "write", "getLongArray");
    private static final VarHandle SHORT = MethodHandles.byteArrayViewVarHandle(short[].class, ByteOrder.BIG_ENDIAN);
    private static final VarHandle INT = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.BIG_ENDIAN);
    private static final VarHandle LONG = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.BIG_ENDIAN);
    private static final int INITIAL = 1 << 16;
    private static final int RETAINED = 1 << 22;
    private static final int CACHED_TEXT_LENGTH = 64;

    private record EncodedText(String value, byte[] bytes) {}

    private final BiConsumer<String, NbtElement> entry = this::entry;
    // A bounded cache owned by this writer, not shared with nested saves on the same thread.
    private final EncodedText[] textCache = new EncodedText[2048];
    private byte[] bytes = new byte[INITIAL];
    private int pos;
    boolean busy;

    /** The array holds {@link #length()} bytes until the next call or {@link #trim()}. */
    byte[] writeCompound(NbtCompound compound) throws IOException {
        pos = 0;
        busy = true;
        try {
            if (PLAIN) {
                put(NbtElement.COMPOUND_TYPE);
                writeText("");
                element(compound);
            } else {
                NbtIo.writeCompound(compound, this);
            }
        } catch (UncheckedIOException e) {
            throw e.getCause();
        } finally {
            busy = false;
        }
        return bytes;
    }

    int length() {
        return pos;
    }

    /** Drops the array of an unusually large chunk, which its thread would otherwise keep. */
    void trim() {
        if (bytes.length > RETAINED) bytes = new byte[INITIAL];
    }

    private void element(NbtElement element) {
        Class<?> type = element.getClass();
        if (type == NbtCompound.class) {
            ((NbtCompound) element).forEach(entry);
            put(0);
        } else if (type == NbtList.class) {
            list((NbtList) element);
        } else if (type == NbtString.class) {
            writeText(((NbtString) element).value());
        } else if (type == NbtLongArray.class) {
            long[] values = ((NbtLongArray) element).getLongArray();
            writeInt(values.length);
            ensure(values.length * Long.BYTES);
            int start = pos;
            for (int i = 0; i < values.length; i++) {
                LONG.set(bytes, start + i * Long.BYTES, values[i]);
            }
            pos += values.length * Long.BYTES;
        } else {
            try {
                element.write(this);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    private void entry(String key, NbtElement value) {
        byte type = value.getType();
        if (type == 0) {
            put(0);
            return;
        }
        // Tick records use six one-letter keys. Type, modified UTF length
        // and a nonzero ASCII character fit in one big-endian store.
        if (key.length() == 1 && key.charAt(0) > 0 && key.charAt(0) <= 127) {
            writeInt(type << 24 | 1 << 8 | key.charAt(0));
        } else {
            put(type);
            writeText(key);
        }
        element(value);
    }

    // NbtList.write: a list of mixed types is stored as compounds, wrapping every other element.
    private void list(NbtList list) {
        if (((INbtList) (Object) list).c2me$entries() instanceof PackedTicks ticks) {
            try {
                if (ticks.writeIfPacked(this)) return;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        int size = list.size();
        byte type = 0;
        for (int i = 0; i < size; i++) {
            byte next = list.get(i).getType();
            if (type == 0) type = next;
            else if (type != next) {
                type = NbtElement.COMPOUND_TYPE;
                break;
            }
        }
        put(type);
        writeInt(size);
        for (int i = 0; i < size; i++) {
            NbtElement element = list.get(i);
            if (type == NbtElement.COMPOUND_TYPE && !(element instanceof NbtCompound compound
                    && !(compound.getSize() == 1 && compound.contains("")))) {
                entry("", element);
                put(0);
            } else {
                element(element);
            }
        }
    }

    private void writeText(String value) {
        int length = value.length();
        if (length == 0) {
            writeShort(0);
        } else if (length <= CACHED_TEXT_LENGTH) {
            int hash = value.hashCode();
            int slot = (hash ^ (hash >>> 16)) & (textCache.length - 1);
            EncodedText hit = textCache[slot];
            if (hit != null && value.equals(hit.value)) {
                byte[] wire = hit.bytes;
                ensure(wire.length);
                System.arraycopy(wire, 0, bytes, pos, wire.length);
                pos += wire.length;
            } else {
                storeText(value, slot);
            }
        } else {
            encodeText(value);
        }
    }

    private void storeText(String value, int slot) {
        int start = pos;
        encodeText(value);
        // Keep the length prefix too, and never point into the reusable chunk buffer.
        textCache[slot] = new EncodedText(value, Arrays.copyOfRange(bytes, start, pos));
    }

    private void encodeText(String value) {
        try {
            new DataOutputStream(this).writeUTF(value);
        } catch (UTFDataFormatException tooLong) { // NbtIo stores an empty string instead.
            LoggerFactory.getLogger("C2ME").error("Failed to write NBT String", tooLong);
            writeShort(0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void ensure(int length) {
        if (length > bytes.length - pos) {
            bytes = Arrays.copyOf(bytes, Math.max(Math.addExact(pos, length), bytes.length * 2));
        }
    }

    private void put(int value) {
        ensure(1);
        bytes[pos++] = (byte) value;
    }

    @Override public void write(int value) { put(value); }

    @Override
    public void write(byte[] b) {
        write(b, 0, b.length);
    }

    @Override
    public void write(byte[] b, int off, int len) {
        Objects.checkFromIndexSize(off, len, b.length);
        ensure(len);
        System.arraycopy(b, off, bytes, pos, len);
        pos += len;
    }

    @Override
    public void writeLong(long value) {
        ensure(Long.BYTES);
        LONG.set(bytes, pos, value);
        pos += Long.BYTES;
    }

    @Override
    public void writeInt(int value) {
        ensure(Integer.BYTES);
        INT.set(bytes, pos, value);
        pos += Integer.BYTES;
    }

    @Override
    public void writeShort(int value) {
        ensure(Short.BYTES);
        SHORT.set(bytes, pos, (short) value);
        pos += Short.BYTES;
    }

    @Override public void writeByte(int value) { put(value); }
    @Override public void writeBoolean(boolean value) { put(value ? 1 : 0); }
    @Override public void writeChar(int value) { writeShort(value); }
    @Override public void writeFloat(float value) { writeInt(Float.floatToIntBits(value)); }
    @Override public void writeDouble(double value) { writeLong(Double.doubleToLongBits(value)); }
    @Override public void writeUTF(String value) { writeText(value); }
    @Override public void writeBytes(String value) throws IOException { new DataOutputStream(this).writeBytes(value); }
    @Override public void writeChars(String value) throws IOException { new DataOutputStream(this).writeChars(value); }
}
