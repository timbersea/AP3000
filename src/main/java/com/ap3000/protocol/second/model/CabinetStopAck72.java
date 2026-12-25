package com.ap3000.protocol.second.model;

/**
 * Device answer to 0x72 (stop cabinet charging without opening the door).
 */
public record CabinetStopAck72(int result, OrderNumber orderNumber) {

    public boolean success() {
        return result == 0;
    }
}
