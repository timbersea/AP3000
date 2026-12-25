package com.ap3000.protocol.second.model;

import java.util.List;

/**
 * Second-edition old heartbeat 0x01.
 * <p>
 * {@code workMode} is {@code -1} when the host follows the V8.6 note that removed this field;
 * the document's table and example still carry the byte, so both shapes are accepted.
 */
public record DeviceHeartbeat01(
        int firmwareVersion,
        int voltage,
        int portCount,
        List<Integer> portStates,
        List<Integer> currentPower,
        List<Integer> peakPower,
        int virtualId,
        int signalStrength,
        int deviceType,
        int ambientTemperature,
        int workMode
) {

    public DeviceHeartbeat01 {
        portStates = List.copyOf(portStates);
        currentPower = List.copyOf(currentPower);
        peakPower = List.copyOf(peakPower);
        if (portStates.size() != portCount || currentPower.size() != portCount || peakPower.size() != portCount) {
            throw new IllegalArgumentException("port arrays must match portCount");
        }
    }

    public boolean hasWorkMode() {
        return workMode >= 0;
    }

    /**
     * Temperature raw bytes use 0 = no sensor, 65 = 0 C; returns null when no sensor is reported.
     */
    public Double ambientTemperatureCelsius() {
        return ambientTemperature == 0 ? null : ambientTemperature - 65.0;
    }
}
