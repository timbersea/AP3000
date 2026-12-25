package com.ap3000.protocol.command;

import java.nio.charset.StandardCharsets;

/**
 * Bounds-checked little-endian reader for command payloads.
 */
public final class PayloadReader {

    private final byte[] data;
    private int position;

    public PayloadReader(byte[] data) {
        this.data = data;
    }

    public static String trimAscii(byte[] bytes) {
        int end = bytes.length;
        while (end > 0) {
            int value = bytes[end - 1] & 0xFF;
            if (value == 0 || value == ' ') {
                end--;
            } else {
                break;
            }
        }
        return new String(bytes, 0, end, StandardCharsets.US_ASCII);
    }

    public int u8() {
        require(1);
        return data[position++] & 0xFF;
    }

    public int u16() {
        require(2);
        int value = (data[position] & 0xFF) | ((data[position + 1] & 0xFF) << 8);
        position += 2;
        return value;
    }

    public long u32() {
        require(4);
        long value = (data[position] & 0xFFL)
                | ((data[position + 1] & 0xFFL) << 8)
                | ((data[position + 2] & 0xFFL) << 16)
                | ((data[position + 3] & 0xFFL) << 24);
        position += 4;
        return value;
    }

    public byte[] bytes(int length) {
        require(length);
        byte[] result = new byte[length];
        System.arraycopy(data, position, result, 0, length);
        position += length;
        return result;
    }

    public String ascii(int length) {
        return trimAscii(bytes(length));
    }

    public int remaining() {
        return data.length - position;
    }

    public void requireEnd(String commandName) {
        if (remaining() != 0) {
            throw new ProtocolDataException(commandName + " payload has " + remaining() + " trailing bytes");
        }
    }

    private void require(int count) {
        if (count < 0 || position + count > data.length) {
            throw new ProtocolDataException("payload is too short at offset " + position
                    + ": need " + count + " more bytes, have " + remaining());
        }
    }
}
