package com.ap3000.protocol.second.model;

/**
 * Charging-port power heartbeat 0x06.
 * <p>
 * The current table adds timestamp and occupancy duration on top of the 41-byte older shape.
 * The codec preserves those appended fields when present.
 */
public record PowerHeartbeat06(
        int port,
        int portStatus,
        int chargeDuration,
        int cumulativeEnergy,
        int startMethod,
        int realtimePower,
        int intervalMaxPower,
        int intervalMinPower,
        int intervalAveragePower,
        OrderNumber orderNumber,
        int intervalEnergy,
        int peakPower,
        int voltage,
        int current,
        int ambientTemperature,
        int portTemperature,
        long timestamp,
        int occupancyDuration
) {

    /**
     * The document says intervalEnergy must be divided by 4800 before use.
     */
    public double intervalEnergyNormalized() {
        return intervalEnergy / 4800.0;
    }

    public double currentAmperes() {
        return current / 1000.0;
    }

    public double cumulativeEnergyKwh() {
        return cumulativeEnergy / 100.0;
    }

    public Double ambientTemperatureCelsius() {
        return ambientTemperature == 0 ? null : ambientTemperature - 65.0;
    }

    public Double portTemperatureCelsius() {
        return portTemperature == 0 ? null : portTemperature - 65.0;
    }
}
