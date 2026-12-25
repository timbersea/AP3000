package com.ap3000.protocol.frame;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.ByteToMessageDecoder;
import io.netty.handler.codec.CorruptedFrameException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Decodes the mixed stream used by the communication module:
 * <ul>
 *     <li>ASCII ICCID sent after connect (20 digits);</li>
 *     <li>ASCII {@code link} heartbeats;</li>
 *     <li>binary DNY frames, optionally split over or combined in TCP segments.</li>
 * </ul>
 * <p>
 * The decoder never assumes a TCP read contains a complete frame.
 */
public final class ProtocolFrameDecoder extends ByteToMessageDecoder {

    private static final Logger log = LoggerFactory.getLogger(ProtocolFrameDecoder.class);

    private static final byte[] DNY = {
            FrameConstants.HEADER_D, FrameConstants.HEADER_N, FrameConstants.HEADER_Y
    };
    private static final byte[] LINK = {'l', 'i', 'n', 'k'};

    private static final int ICCID_LENGTH = 20;
    private static final int MIN_DELIMITED_ICCID_LENGTH = 18;

    private final int maxBodyLength;

    public ProtocolFrameDecoder(int maxBodyLength) {
        if (maxBodyLength < FrameConstants.BODY_MIN_LENGTH) {
            throw new IllegalArgumentException("maxBodyLength is smaller than the minimum DNY body");
        }
        this.maxBodyLength = maxBodyLength;
    }

    private static boolean matches(ByteBuf in, byte[] token) {
        if (in.readableBytes() < token.length) {
            return false;
        }
        int start = in.readerIndex();
        for (int i = 0; i < token.length; i++) {
            if (in.getByte(start + i) != token[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean isIncompletePrefix(ByteBuf in, byte[] token) {
        int readable = in.readableBytes();
        if (readable == 0 || readable >= token.length) {
            return false;
        }
        int start = in.readerIndex();
        for (int i = 0; i < readable; i++) {
            if (in.getByte(start + i) != token[i]) {
                return false;
            }
        }
        return true;
    }

    private static int countDigits(ByteBuf in, int start, int readable) {
        int count = 0;
        while (count < readable && isDigit(in.getUnsignedByte(start + count))) {
            count++;
        }
        return count;
    }

    private static boolean isDigit(int value) {
        return value >= '0' && value <= '9';
    }

    private static boolean isIgnorable(int value) {
        return value == '\r' || value == '\n' || value == ' ' || value == '\t' || value == 0;
    }

    private static String readAscii(ByteBuf in, int length) {
        byte[] bytes = new byte[length];
        in.readBytes(bytes);
        return new String(bytes, StandardCharsets.US_ASCII);
    }

    @Override
    protected void decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
        while (in.isReadable()) {
            int start = in.readerIndex();
            int readable = in.readableBytes();

            if (matches(in, DNY)) {
                if (!decodeFrame(in, out)) {
                    return;
                }
                continue;
            }
            if (isIncompletePrefix(in, DNY)) {
                return;
            }

            if (matches(in, LINK)) {
                in.skipBytes(LINK.length);
                out.add(LinkHeartbeat.INSTANCE);
                continue;
            }
            if (isIncompletePrefix(in, LINK)) {
                return;
            }

            int first = in.getUnsignedByte(start);
            if (isDigit(first)) {
                int digits = countDigits(in, start, readable);
                if (digits >= ICCID_LENGTH) {
                    out.add(new IccidMessage(readAscii(in, ICCID_LENGTH)));
                    continue;
                }
                if (digits == readable) {
                    // A partial ICCID: wait for the rest of the TCP stream.
                    return;
                }
                if (digits >= MIN_DELIMITED_ICCID_LENGTH) {
                    // A shorter ICCID is tolerated only when a delimiter or the next token follows.
                    out.add(new IccidMessage(readAscii(in, digits)));
                    continue;
                }
                log.debug("丢弃无法识别的数字文本, length={}", digits);
                in.skipBytes(digits);
                continue;
            }

            if (isIgnorable(first)) {
                in.skipBytes(1);
                continue;
            }

            log.debug("丢弃无法识别的字节 0x{}", Integer.toHexString(first));
            in.skipBytes(1);
        }
    }

    /**
     * @return true when all bytes of the candidate frame were present and consumed;
     * false when the decoder must wait for more TCP data.
     */
    private boolean decodeFrame(ByteBuf in, List<Object> out) {
        if (in.readableBytes() < FrameConstants.PREFIX_LENGTH) {
            return false;
        }
        int start = in.readerIndex();
        int bodyLength = in.getUnsignedShortLE(start + 3);
        if (bodyLength < FrameConstants.BODY_MIN_LENGTH || bodyLength > maxBodyLength) {
            throw new CorruptedFrameException("invalid DNY body length " + bodyLength
                    + ", allowed range is " + FrameConstants.BODY_MIN_LENGTH + ".." + maxBodyLength);
        }

        int totalLength = FrameConstants.PREFIX_LENGTH + bodyLength;
        if (in.readableBytes() < totalLength) {
            return false;
        }

        int expectedChecksum = in.getUnsignedShortLE(start + totalLength - 2);
        int actualChecksum = 0;
        for (int i = 0; i < totalLength - 2; i++) {
            actualChecksum = (actualChecksum + in.getUnsignedByte(start + i)) & 0xFFFF;
        }
        if (expectedChecksum != actualChecksum) {
            throw new CorruptedFrameException(String.format(
                    "DNY checksum mismatch: expected 0x%04X but got 0x%04X", expectedChecksum, actualChecksum));
        }

        in.skipBytes(FrameConstants.PREFIX_LENGTH);
        long physicalId = in.readUnsignedIntLE();
        int messageId = in.readUnsignedShortLE();
        int command = in.readUnsignedByte();
        byte[] data = new byte[FrameConstants.dataLengthForBody(bodyLength)];
        in.readBytes(data);
        in.skipBytes(FrameConstants.CHECKSUM_LENGTH);

        out.add(new DnyFrame(physicalId, messageId, command, data));
        return true;
    }
}
