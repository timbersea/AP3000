package com.ap3000.protocol.frame;

import com.ap3000.protocol.TestSupport;
import com.ap3000.protocol.command.PayloadCodec;
import com.ap3000.protocol.command.ProtocolDataException;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DnyFrameCodecTest {

    private static final String TIME_REQUEST =
            "44 4E 59 09 00 84 26 D6 09 05 00 12 94 02";
    private static final String TIME_ANSWER =
            "44 4E 59 0D 00 84 26 D6 09 05 00 12 DE 5C A9 5F DA 04";
    private static final String HEARTBEAT =
            "44 4E 59 29 00 84 26 D6 09 04 00 11 65 00 01 5C 5C A9 5F 1F 06 "
                    + "38 39 38 36 30 34 31 33 31 36 31 38 39 32 30 30 39 32 37 35 50 D8 01 3F 0A";

    @Test
    void decodesDocumentTimeSyncRequest() {
        DnyFrame frame = DnyFrameCodec.decode(TestSupport.hex(TIME_REQUEST));

        assertEquals(0x09D62684L, frame.physicalId());
        assertEquals(5, frame.messageId());
        assertEquals(0x12, frame.command());
        assertEquals(0, frame.data().length);
        assertEquals(9, frame.bodyLength());
        assertEquals(14, frame.totalLength());
        assertArrayEquals(TestSupport.hex(TIME_REQUEST), DnyFrameCodec.encode(frame));
    }

    @Test
    void encodesDocumentTimeSyncAnswer() {
        byte[] data = PayloadCodec.encodeTimeSync(1604934878L);
        DnyFrame frame = new DnyFrame(0x09D62684L, 5, 0x12, data);

        assertArrayEquals(TestSupport.hex(TIME_ANSWER), DnyFrameCodec.encode(frame));
        DnyFrame decoded = DnyFrameCodec.decode(TestSupport.hex(TIME_ANSWER));
        assertEquals(1604934878L, PayloadCodec.decodeTimeSync(decoded.data()));
    }

    @Test
    void decodesTheHeartbeatExampleThatOmitsImeiAndModuleVersion() {
        DnyFrame frame = DnyFrameCodec.decode(TestSupport.hex(HEARTBEAT));

        assertEquals(0x09D62684L, frame.physicalId());
        assertEquals(4, frame.messageId());
        assertEquals(0x11, frame.command());
        assertEquals(32, frame.data().length);
        assertEquals(41, frame.bodyLength());
    }

    @Test
    void rejectsACorruptedChecksum() {
        byte[] bytes = TestSupport.hex(TIME_REQUEST);
        bytes[bytes.length - 1] ^= 0x01;

        assertThrows(ProtocolDataException.class, () -> DnyFrameCodec.decode(bytes));
    }

    @Test
    void decodesAFrameSplitOverTwoTcpSegments() {
        EmbeddedChannel channel = new EmbeddedChannel(new ProtocolFrameDecoder(512));
        byte[] frame = TestSupport.hex(TIME_REQUEST);

        assertFalse(channel.writeInbound(Unpooled.wrappedBuffer(frame, 0, 6)));
        assertNull(channel.readInbound());

        assertTrue(channel.writeInbound(Unpooled.wrappedBuffer(frame, 6, frame.length - 6)));
        DnyFrame decoded = channel.readInbound();
        assertNotNull(decoded);
        assertEquals(0x09D62684L, decoded.physicalId());
        assertEquals(5, decoded.messageId());
        assertEquals(0x12, decoded.command());
        channel.finishAndReleaseAll();
    }

    @Test
    void decodesTwoFramesFromOneTcpSegment() {
        EmbeddedChannel channel = new EmbeddedChannel(new ProtocolFrameDecoder(512));
        byte[] first = TestSupport.hex(TIME_REQUEST);
        byte[] second = TestSupport.hex(TIME_ANSWER);
        ByteBuf buffer = Unpooled.buffer(first.length + second.length);
        buffer.writeBytes(first).writeBytes(second);

        assertTrue(channel.writeInbound(buffer));
        DnyFrame one = channel.readInbound();
        DnyFrame two = channel.readInbound();
        assertNotNull(one);
        assertNotNull(two);
        assertEquals(0x12, one.command());
        assertEquals(1604934878L, PayloadCodec.decodeTimeSync(two.data()));
        assertNull(channel.readInbound());
        channel.finishAndReleaseAll();
    }

    @Test
    void parsesIccidLinkAndFramesFromAMixedTextAndBinaryStream() {
        EmbeddedChannel channel = new EmbeddedChannel(new ProtocolFrameDecoder(512));
        String iccid = "89860413161892009275";
        byte[] frame = TestSupport.hex(TIME_REQUEST);

        channel.writeInbound(Unpooled.copiedBuffer(TestSupport.ascii(iccid.substring(0, 10))));
        assertNull(channel.readInbound());
        channel.writeInbound(Unpooled.copiedBuffer(TestSupport.ascii(iccid.substring(10))));
        IccidMessage iccidMessage = assertInstanceOf(IccidMessage.class, channel.readInbound());
        assertEquals(iccid, iccidMessage.iccid());

        channel.writeInbound(Unpooled.copiedBuffer(TestSupport.ascii("li")));
        assertNull(channel.readInbound());
        channel.writeInbound(Unpooled.copiedBuffer(TestSupport.ascii("nk")));
        assertInstanceOf(LinkHeartbeat.class, channel.readInbound());

        ByteBuf mixed = Unpooled.buffer();
        mixed.writeBytes(TestSupport.ascii("link"));
        mixed.writeBytes(frame);
        channel.writeInbound(mixed);
        assertInstanceOf(LinkHeartbeat.class, channel.readInbound());
        DnyFrame decoded = assertInstanceOf(DnyFrame.class, channel.readInbound());
        assertEquals(0x12, decoded.command());
        channel.finishAndReleaseAll();
    }

    @Test
    void acceptsTheLegacyF9PacketWhoseBodyIs269Bytes() {
        byte[] firmwareChunk = new byte[256];
        byte[] data = PayloadCodec.encodeUpgradePacket(1, 1, firmwareChunk);
        DnyFrame frame = new DnyFrame(0x09D62684L, 7, 0xF9, data);
        byte[] encoded = DnyFrameCodec.encode(frame);

        assertEquals(274, encoded.length);
        assertEquals(269, frame.bodyLength());
        EmbeddedChannel channel = new EmbeddedChannel(new ProtocolFrameDecoder(512));
        assertTrue(channel.writeInbound(Unpooled.wrappedBuffer(encoded)));
        DnyFrame decoded = assertInstanceOf(DnyFrame.class, channel.readInbound());
        assertEquals(0xF9, decoded.command());
        assertEquals(260, decoded.data().length);
        channel.finishAndReleaseAll();
    }
}
