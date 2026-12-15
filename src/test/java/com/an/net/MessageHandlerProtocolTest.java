package com.an.net;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessageHandlerProtocolTest {
    private Logger logger;
    private Level previousLevel;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void setUp() {
        logger = (Logger) LoggerFactory.getLogger(MessageHandler.class);
        previousLevel = logger.getLevel();
        logger.setLevel(Level.DEBUG);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
        logger.setLevel(previousLevel);
    }

    @Test
    void heartbeat01_peakPowerArrayHasOneEntryPerPort() {
        // 01 心跳：2 个端口，当前功率 [0, 228]，峰值功率 [0, 571]
        byte[] data = ByteBufUtil.decodeHexDump("7E008C080200030000E40000003B022907022000");
        EmbeddedChannel channel = sendFrame(14100694, (byte) 0x04, (short) 0x0B90, 0x01, data);
        try {
            String heartbeatLog = appender.list.stream()
                    .map(ILoggingEvent::getFormattedMessage)
                    .filter(m -> m.contains("heartbeat data"))
                    .findFirst()
                    .orElseThrow();
            assertTrue(heartbeatLog.contains("peakPower=[0, 571]"),
                    "峰值功率应只包含每端口一个值，实际日志: " + heartbeatLog);
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test
    void swipingCard02_replyUsesAccountStatusInsteadOfCardType() {
        ByteBuf data = Unpooled.buffer();
        data.writeIntLE(0x11223344);
        data.writeByte(1); // 新卡
        data.writeByte(2); // 端口号
        data.writeShortLE(100); // 余额
        data.writeIntLE(123456); // 时间戳
        data.writeByte(0); // 卡2长度
        byte[] payload = ByteBufUtil.getBytes(data);
        data.release();

        EmbeddedChannel channel = sendFrame(14100695, (byte) 0x04, (short) 0x0B91, 0x02, payload);
        try {
            ByteBuf outbound = channel.readOutbound();
            assertNotNull(outbound, "0x02 应返回刷卡应答");
            byte[] frame = ByteBufUtil.getBytes(outbound);
            outbound.release();
            // DNY(3)+len(2)+physicalId(4)+messageId(2)+command(1) 后为应答数据
            assertEquals(11, frame.length - 12 - 2);
            assertEquals(0, frame[12 + 4], "账户状态不应直接复用请求中的卡片类型");
            assertEquals(2, frame[12 + 10]);
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test
    void alarm42_readsSinglePushTypeByte() {
        EmbeddedChannel channel = sendFrame(14100696, (byte) 0x04, (short) 0x0B92, 0x42, new byte[]{1});
        try {
            boolean infoLogged = appender.list.stream()
                    .anyMatch(e -> e.getLevel() == Level.INFO
                            && e.getFormattedMessage().contains("pushType")
                            && e.getFormattedMessage().contains("[1]"));
            boolean errorLogged = appender.list.stream().anyMatch(e -> e.getLevel() == Level.ERROR);
            assertTrue(infoLogged, "0x42 应正确读取一个字节的推送类型");
            assertFalse(errorLogged, "0x42 解析不应抛异常");
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test
    void startChargeResponse82_readsTwoByteWaitPort() {
        ByteBuf data = Unpooled.buffer();
        data.writeByte(0); // 应答成功
        data.writeLongLE(0L);
        data.writeLongLE(0x0102030405060708L); // 16 字节订单号
        data.writeByte(1); // 端口号
        data.writeShortLE(0x1234); // 待充端口
        byte[] payload = ByteBufUtil.getBytes(data);
        data.release();

        EmbeddedChannel channel = sendFrame(14100697, (byte) 0x04, (short) 0x0B93, 0x82, payload);
        try {
            String log = appender.list.stream()
                    .map(ILoggingEvent::getFormattedMessage)
                    .filter(m -> m.contains("waitPort"))
                    .findFirst()
                    .orElseThrow();
            assertTrue(log.contains("waitPort:[4660]"), "待充端口应按 2 字节小端读取，实际日志: " + log);
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test
    void exceptionCaught_logsThrowableWithoutDanglingPlaceholder() {
        EmbeddedChannel channel = new EmbeddedChannel(new ChannelInboundHandlerAdapter());
        try {
            ChannelHandlerContext ctx = channel.pipeline().firstContext();
            new MessageHandler().exceptionCaught(ctx, new RuntimeException("boom"));
            ILoggingEvent event = appender.list.stream()
                    .filter(e -> e.getFormattedMessage().contains("exceptionCaught"))
                    .findFirst()
                    .orElseThrow();
            assertFalse(event.getFormattedMessage().contains("{}"),
                    "异常日志不应残留未替换的占位符: " + event.getFormattedMessage());
            assertNotNull(event.getThrowableProxy(), "异常堆栈应被记录");
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    private EmbeddedChannel sendFrame(int pileCode, byte deviceType, short messageId, int command, byte[] data) {
        UDianPackage pkg = new UDianPackage();
        pkg.setDny("DNY");
        pkg.setPhysicalId(UDianPackage.pileCode2PhysicalId(pileCode, deviceType));
        pkg.setMessageId(messageId);
        pkg.setCommand(command);
        pkg.setData(data);
        pkg.setLength(pkg.calLength());
        pkg.setCheck((short) AP3000Codec.calCheck(pkg));

        EmbeddedChannel channel = new EmbeddedChannel(new AP3000Codec(), new MessageHandler());
        channel.writeInbound(Unpooled.copiedBuffer(ByteBufUtil.decodeHexDump(pkg.toHexString())));
        channel.flush();
        return channel;
    }
}
