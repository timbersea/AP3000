package com.ap3000.protocol.frame;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;

/**
 * Encodes outbound {@link DnyFrame} objects into DNY wire bytes.
 */
public final class DnyFrameEncoder extends MessageToByteEncoder<DnyFrame> {

    @Override
    protected void encode(ChannelHandlerContext ctx, DnyFrame msg, ByteBuf out) {
        out.writeBytes(DnyFrameCodec.encode(msg));
    }
}
