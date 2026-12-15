package com.an.net;

import com.an.dto.StartCharge;
import com.an.dto.StartChargeResp;
import com.an.dto.StopCharge;
import com.an.dto.StopChargeResp;
import com.an.service.AP3000Service;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelHandlerContext;
import io.netty.util.Attribute;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class AP3000ServiceTest {

    private static byte[] startChargeResponse(byte[] orderId, int port, int waitPort) {
        ByteBuf buf = Unpooled.buffer();
        buf.writeByte(0);
        buf.writeBytes(orderId);
        buf.writeByte(port);
        buf.writeShortLE(waitPort);
        byte[] data = ByteBufUtil.getBytes(buf);
        buf.release();
        return data;
    }

    private static ChannelHandlerContext mockContext(int pileCode, AtomicReference<UDianPackage> sent,
                                                     Function<UDianPackage, byte[]> responder) {
        ChannelHandlerContext ctx = Mockito.mock(ChannelHandlerContext.class);
        Channel channel = Mockito.mock(Channel.class, Mockito.RETURNS_DEEP_STUBS);
        Mockito.when(ctx.channel()).thenReturn(channel);
        Mockito.when(channel.isActive()).thenReturn(true);

        Attribute<Long> tsAttr = Mockito.mock(Attribute.class);
        Mockito.when(channel.attr(GlobalContext.activeTimestamp)).thenReturn(tsAttr);
        Mockito.when(tsAttr.get()).thenReturn(System.currentTimeMillis());

        Attribute<Integer> pileAttr = Mockito.mock(Attribute.class);
        Mockito.when(channel.attr(GlobalContext.pileCodeAttr)).thenReturn(pileAttr);
        Mockito.when(pileAttr.get()).thenReturn(pileCode);

        Attribute<Byte> typeAttr = Mockito.mock(Attribute.class);
        Mockito.when(channel.attr(GlobalContext.deviceTypeAttr)).thenReturn(typeAttr);
        Mockito.when(typeAttr.get()).thenReturn((byte) 0x04);

        Mockito.when(ctx.writeAndFlush(ArgumentMatchers.any())).thenAnswer(invocation -> {
            UDianPackage req = invocation.getArgument(0);
            assertNotNull(req);
            sent.set(req);
            GlobalContext.completeResponse(req.getReply(responder.apply(req)));
            return Mockito.mock(ChannelFuture.class);
        });

        GlobalContext.online(pileCode, ctx);
        return ctx;
    }

    @Test
    void sendReturnsResponsePayloadBytes() {
        int pileCode = 61001;
        byte[] payload = new byte[]{0x11, 0x22};
        byte[] responseData = new byte[]{0x7F, 0x00, (byte) 0xFF};
        AtomicReference<UDianPackage> sent = new AtomicReference<>();
        ChannelHandlerContext ctx = mockContext(pileCode, sent, req -> responseData);
        try {
            byte[] result = new AP3000Service().send(pileCode, (byte) 0x87, ByteBuffer.wrap(payload));
            assertArrayEquals(responseData, result);
            assertArrayEquals(payload, sent.get().getData());
            assertEquals(0x87, sent.get().getCommand() & 0xFF);
        } finally {
            GlobalContext.offline(ctx);
        }
    }

    @Test
    void startChargeCommandWritesSixteenByteOrderIdAndParsesResponse() {
        int pileCode = 61002;
        byte[] requestOrderId = new byte[16];
        for (int i = 0; i < requestOrderId.length; i++) {
            requestOrderId[i] = (byte) (0x10 + i);
        }
        byte[] responseOrderId = new byte[16];
        for (int i = 0; i < responseOrderId.length; i++) {
            responseOrderId[i] = (byte) (0xA0 + i);
        }
        AtomicReference<UDianPackage> sent = new AtomicReference<>();
        ChannelHandlerContext ctx = mockContext(pileCode, sent, req -> startChargeResponse(responseOrderId, 2, 0x1234));
        try {
            StartCharge p = new StartCharge();
            p.setPileCode(pileCode);
            p.setFeeType((byte) 1);
            p.setBalanceValidateDate(1234);
            p.setPort((byte) 3);
            p.setChargeCommand((byte) 1);
            p.setChargeTimeElectric((short) 600);
            p.setOrderId(requestOrderId);
            p.setMaxChargeTime((short) 7200);
            p.setMaxChargePower((short) 5000);
            p.setQRCodeLight((byte) 1);
            p.setLongChargeMode((byte) 0);
            p.setExtraChargeTime((short) 300);
            p.setSkipShortCircuitCheck((byte) 0);

            StartChargeResp resp = new AP3000Service().startChargeCommand(p);

            byte[] requestData = sent.get().getData();
            assertEquals(34, requestData.length, "0x82 请求数据长度应为协议定义的 34 字节");
            assertArrayEquals(requestOrderId, java.util.Arrays.copyOfRange(requestData, 9, 25));

            assertEquals(pileCode, resp.getPileCode());
            assertEquals(0, resp.getResp());
            assertArrayEquals(responseOrderId, resp.getOrderId());
            assertEquals(2, resp.getPort());
            assertEquals(0x1234, resp.getWaitPort());
        } finally {
            GlobalContext.offline(ctx);
        }
    }

    @Test
    void startChargeCommandKeepsLegacyEightByteOrderIdCompatible() {
        int pileCode = 61003;
        byte[] legacyOrderId = new byte[]{1, 2, 3, 4, 5, 6, 7, 8};
        AtomicReference<UDianPackage> sent = new AtomicReference<>();
        ChannelHandlerContext ctx = mockContext(pileCode, sent,
                req -> startChargeResponse(new byte[16], 1, 0));
        try {
            StartCharge p = new StartCharge();
            p.setPileCode(pileCode);
            p.setOrderId(legacyOrderId);

            new AP3000Service().startChargeCommand(p);

            byte[] requestData = sent.get().getData();
            assertEquals(34, requestData.length);
            assertArrayEquals(new byte[8], java.util.Arrays.copyOfRange(requestData, 9, 17));
            assertArrayEquals(legacyOrderId, java.util.Arrays.copyOfRange(requestData, 17, 25));
        } finally {
            GlobalContext.offline(ctx);
        }
    }

    @Test
    void stopChargeWritesSixteenByteOrderIdAndParsesResponse() {
        int pileCode = 61004;
        byte[] requestOrderNo = new byte[16];
        for (int i = 0; i < requestOrderNo.length; i++) {
            requestOrderNo[i] = (byte) (0x30 + i);
        }
        byte[] responseOrderNo = new byte[16];
        for (int i = 0; i < responseOrderNo.length; i++) {
            responseOrderNo[i] = (byte) (0xB0 + i);
        }
        AtomicReference<UDianPackage> sent = new AtomicReference<>();
        ChannelHandlerContext ctx = mockContext(pileCode, sent, req -> {
            ByteBuf buf = Unpooled.buffer();
            buf.writeByte(0);
            buf.writeBytes(responseOrderNo);
            byte[] data = ByteBufUtil.getBytes(buf);
            buf.release();
            return data;
        });
        try {
            StopCharge p = new StopCharge();
            p.setPileCode(pileCode);
            p.setPort((byte) 4);
            p.setOrderNo(requestOrderNo);

            StopChargeResp resp = new AP3000Service().stopCharge(p);

            byte[] requestData = sent.get().getData();
            assertEquals(17, requestData.length, "0x72 请求数据应为端口 1 字节 + 订单号 16 字节");
            assertEquals(4, requestData[0]);
            assertArrayEquals(requestOrderNo, java.util.Arrays.copyOfRange(requestData, 1, 17));

            assertEquals(pileCode, resp.getPileCode());
            assertEquals(0, resp.getResp());
            assertArrayEquals(responseOrderNo, resp.getOrderNo());
        } finally {
            GlobalContext.offline(ctx);
        }
    }
}
