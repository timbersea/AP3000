package com.ap3000.protocol.command;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Growable little-endian writer for command payloads.
 */
public final class PayloadWriter {

    private byte[] buffer = new byte[64];
    private int size;

    public PayloadWriter u8(int value) {
        ensure(1);
        buffer[size++] = (byte) value;
        return this;
    }

    public PayloadWriter u16(int value) {
        ensure(2);
        buffer[size++] = (byte) (value & 0xFF);
        buffer[size++] = (byte) ((value >>> 8) & 0xFF);
        return this;
    }

    public PayloadWriter u32(long value) {
        ensure(4);
        buffer[size++] = (byte) (value & 0xFF);
        buffer[size++] = (byte) ((value >>> 8) & 0xFF);
        buffer[size++] = (byte) ((value >>> 16) & 0xFF);
        buffer[size++] = (byte) ((value >>> 24) & 0xFF);
        return this;
    }

    public PayloadWriter bytes(byte[] values) {
        ensure(values.length);
        System.arraycopy(values, 0, buffer, size, values.length);
        size += values.length;
        return this;
    }

    /**
     * Writes a fixed-width, NUL-padded ASCII field.
     */
    public PayloadWriter ascii(String value, int width) {
        byte[] encoded = (value == null ? "" : value).getBytes(StandardCharsets.US_ASCII);
        if (encoded.length > width) {
            throw new ProtocolDataException("ASCII field is " + encoded.length
                    + " bytes, maximum is " + width);
        }
        ensure(width);
        System.arraycopy(encoded, 0, buffer, size, encoded.length);
        Arrays.fill(buffer, size + encoded.length, size + width, (byte) 0);
        size += width;
        return this;
    }

    public byte[] toByteArray() {
        return Arrays.copyOf(buffer, size);
    }

    private void ensure(int additional) {
        int needed = size + additional;
        if (needed > buffer.length) {
            int capacity = Math.max(needed, buffer.length * 2);
            buffer = Arrays.copyOf(buffer, capacity);
        }
    }
}
