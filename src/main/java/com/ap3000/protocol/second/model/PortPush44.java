package com.ap3000.protocol.second.model;

/**
 * Port push 0x44. Push type 1 means the cabinet door is not closed properly.
 */
public record PortPush44(int pushType, int port, OrderNumber orderNumber) {
}
