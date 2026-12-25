package com.ap3000.protocol.frame;

import java.util.Arrays;

/**
 * One binary DNY protocol frame.
 *
 * @param physicalId unsigned 32-bit physical id
 * @param messageId  unsigned 16-bit message id
 * @param command    unsigned 8-bit command
 * @param data       command payload, possibly empty
 */
public record DnyFrame(long physicalId, int messageId, int command, byte[] data) implements ProtocolMessage {

    public DnyFrame {
        if (physicalId < 0 || physicalId > 0xFFFF_FFFFL) {
            throw new IllegalArgumentException("physicalId must be an unsigned 32-bit value");
        }
        if (messageId < 0 || messageId > 0xFFFF) {
            throw new IllegalArgumentException("messageId must be an unsigned 16-bit value");
        }
        if (command < 0 || command > 0xFF) {
            throw new IllegalArgumentException("command must be an unsigned 8-bit value");
        }
        data = data == null ? new byte[0] : data.clone();
    }

    @Override
    public byte[] data() {
        return data.clone();
    }

    public int bodyLength() {
        return FrameConstants.bodyLengthForData(data.length);
    }

    public int totalLength() {
        return FrameConstants.totalLengthForData(data.length);
    }

    public byte[] toByteArray() {
        return DnyFrameCodec.encode(this);
    }

    @Override
    public String toString() {
        return "DnyFrame{physicalId=0x" + Long.toHexString(physicalId)
                + ", messageId=0x" + Integer.toHexString(messageId)
                + ", command=0x" + Integer.toHexString(command)
                + ", data=" + Arrays.toString(data) + "}";
    }
}
