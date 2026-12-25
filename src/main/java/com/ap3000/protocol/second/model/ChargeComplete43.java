package com.ap3000.protocol.second.model;

/**
 * Charging-cabinet completion notification without settlement 0x43.
 */
public record ChargeComplete43(
        int chargeDuration,
        int maxPower,
        int energy,
        int port,
        int startMethod,
        long cardOrCode,
        int stopReason,
        OrderNumber orderNumber
) {

    public double energyKwh() {
        return energy / 100.0;
    }
}
