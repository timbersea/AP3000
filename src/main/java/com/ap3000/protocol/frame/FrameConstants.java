package com.ap3000.protocol.frame;

/**
 * Fixed layout constants of the binary frame described in the protocol document.
 *
 * <pre>
 * DNY | length (2, LE) | physical id (4, LE) | message id (2, LE) | command (1) | data (n) | checksum (2, LE)
 * </pre>
 * <p>
 * {@code length} counts everything after the length field: physical id, message id, command,
 * data and checksum. The checksum is the 16-bit unsigned sum of every byte from {@code D}
 * through the last data byte, including the length field.
 */
public final class FrameConstants {

    public static final int HEADER_LENGTH = 3;
    public static final int LENGTH_FIELD_LENGTH = 2;
    public static final int PREFIX_LENGTH = HEADER_LENGTH + LENGTH_FIELD_LENGTH;
    public static final int PHYSICAL_ID_LENGTH = 4;
    public static final int MESSAGE_ID_LENGTH = 2;
    public static final int COMMAND_LENGTH = 1;
    public static final int CHECKSUM_LENGTH = 2;

    /**
     * physical id + message id + command + checksum (data length 0).
     */
    public static final int BODY_MIN_LENGTH = PHYSICAL_ID_LENGTH + MESSAGE_ID_LENGTH + COMMAND_LENGTH + CHECKSUM_LENGTH;
    public static final int MIN_FRAME_LENGTH = PREFIX_LENGTH + BODY_MIN_LENGTH;

    /**
     * The document says a packet carries at most 256 bytes, but the old 0xF9 upgrade packet
     * itself has 260 data bytes and a 269 byte body. A larger decoder ceiling keeps both
     * requirements satisfiable.
     */
    public static final int DEFAULT_MAX_BODY_LENGTH = 512;

    public static final byte HEADER_D = 0x44;
    public static final byte HEADER_N = 0x4E;
    public static final byte HEADER_Y = 0x59;

    private FrameConstants() {
    }

    public static int bodyLengthForData(int dataLength) {
        return BODY_MIN_LENGTH + dataLength;
    }

    public static int totalLengthForData(int dataLength) {
        return PREFIX_LENGTH + bodyLengthForData(dataLength);
    }

    public static int dataLengthForBody(int bodyLength) {
        return bodyLength - BODY_MIN_LENGTH;
    }
}
