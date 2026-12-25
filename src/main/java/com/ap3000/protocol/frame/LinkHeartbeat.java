package com.ap3000.protocol.frame;

/**
 * Fixed ASCII {@code link} heartbeat sent by the communication module.
 */
public record LinkHeartbeat() implements ProtocolMessage {

    public static final LinkHeartbeat INSTANCE = new LinkHeartbeat();
    public static final String TOKEN = "link";
}
