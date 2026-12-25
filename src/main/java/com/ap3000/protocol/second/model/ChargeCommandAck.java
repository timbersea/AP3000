package com.ap3000.protocol.second.model;

/**
 * Device answer to 0x82.
 */
public record ChargeCommandAck(
        int result,
        OrderNumber orderNumber,
        int port,
        int pendingPorts
) {

    public boolean success() {
        return result == 0;
    }

    public boolean isPending(int port) {
        return port >= 0 && port < 16 && (pendingPorts & (1 << port)) != 0;
    }
}
