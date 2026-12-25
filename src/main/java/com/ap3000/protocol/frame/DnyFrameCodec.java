package com.ap3000.protocol.frame;

import com.ap3000.protocol.command.ProtocolDataException;

/**
 * Stateless byte-array codec for one DNY frame. The streaming decoder in
 * {@link ProtocolFrameDecoder} performs the same validation while working on a Netty buffer.
 */
public final class DnyFrameCodec {

    private DnyFrameCodec() {
    }

    public static byte[] encode(DnyFrame frame) {
        byte[] data = frame.data();
        byte[] result = new byte[frame.totalLength()];

        result[0] = FrameConstants.HEADER_D;
        result[1] = FrameConstants.HEADER_N;
        result[2] = FrameConstants.HEADER_Y;
        writeU16(result, 3, frame.bodyLength());
        writeU32(result, 5, frame.physicalId());
        writeU16(result, 9, frame.messageId());
        result[11] = (byte) frame.command();
        System.arraycopy(data, 0, result, 12, data.length);
        int checksum = checksum(result, 0, result.length - 2);
        writeU16(result, result.length - 2, checksum);
        return result;
    }

    public static DnyFrame decode(byte[] bytes) {
        if (bytes == null) {
            throw new ProtocolDataException("frame bytes must not be null");
        }
        if (bytes.length < FrameConstants.MIN_FRAME_LENGTH) {
            throw new ProtocolDataException("frame too short: " + bytes.length);
        }
        if (bytes[0] != FrameConstants.HEADER_D || bytes[1] != FrameConstants.HEADER_N
                || bytes[2] != FrameConstants.HEADER_Y) {
            throw new ProtocolDataException("invalid DNY header");
        }
        int bodyLength = readU16(bytes, 3);
        if (bodyLength < FrameConstants.BODY_MIN_LENGTH
                || bodyLength > FrameConstants.DEFAULT_MAX_BODY_LENGTH) {
            throw new ProtocolDataException("invalid body length: " + bodyLength);
        }
        int expectedLength = FrameConstants.PREFIX_LENGTH + bodyLength;
        if (bytes.length != expectedLength) {
            throw new ProtocolDataException("frame length mismatch: expected " + expectedLength
                    + " but got " + bytes.length);
        }
        int expectedChecksum = readU16(bytes, expectedLength - 2);
        int actualChecksum = checksum(bytes, 0, expectedLength - 2);
        if (expectedChecksum != actualChecksum) {
            throw new ProtocolDataException(String.format(
                    "checksum mismatch: expected 0x%04X but got 0x%04X", expectedChecksum, actualChecksum));
        }

        long physicalId = readU32(bytes, 5);
        int messageId = readU16(bytes, 9);
        int command = Byte.toUnsignedInt(bytes[11]);
        int dataLength = bodyLength - FrameConstants.BODY_MIN_LENGTH;
        byte[] data = new byte[dataLength];
        System.arraycopy(bytes, 12, data, 0, dataLength);
        return new DnyFrame(physicalId, messageId, command, data);
    }

    /**
     * 16-bit unsigned checksum over {@code [offset, offset + length)}.
     */
    public static int checksum(byte[] bytes, int offset, int length) {
        int sum = 0;
        for (int i = offset; i < offset + length; i++) {
            sum = (sum + (bytes[i] & 0xFF)) & 0xFFFF;
        }
        return sum;
    }

    public static int readU16(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF) | ((bytes[offset + 1] & 0xFF) << 8);
    }

    public static long readU32(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFFL)
                | ((bytes[offset + 1] & 0xFFL) << 8)
                | ((bytes[offset + 2] & 0xFFL) << 16)
                | ((bytes[offset + 3] & 0xFFL) << 24);
    }

    public static void writeU16(byte[] target, int offset, int value) {
        target[offset] = (byte) (value & 0xFF);
        target[offset + 1] = (byte) ((value >>> 8) & 0xFF);
    }

    public static void writeU32(byte[] target, int offset, long value) {
        target[offset] = (byte) (value & 0xFF);
        target[offset + 1] = (byte) ((value >>> 8) & 0xFF);
        target[offset + 2] = (byte) ((value >>> 16) & 0xFF);
        target[offset + 3] = (byte) ((value >>> 24) & 0xFF);
    }
}
