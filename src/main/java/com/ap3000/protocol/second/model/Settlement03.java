package com.ap3000.protocol.second.model;

/**
 * Second-edition settlement upload 0x03.
 * <p>
 * The document's example uses the older 31-byte shape. Current firmware may append a
 * 4-byte timestamp and a 2-byte occupancy duration; both default to 0 when absent.
 */
public record Settlement03(
        int chargeDuration,
        int maxPower,
        int energy,
        int port,
        int startMethod,
        long cardOrCode,
        int stopReason,
        OrderNumber orderNumber,
        int secondMaxPower,
        long timestamp,
        int occupancyDuration
) {

    public double energyKwh() {
        return energy / 100.0;
    }
}
