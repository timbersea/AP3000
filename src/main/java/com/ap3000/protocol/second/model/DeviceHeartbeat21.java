package com.ap3000.protocol.second.model;

import java.util.List;

/**
 * Second-edition new heartbeat 0x21.
 */
public record DeviceHeartbeat21(
        int voltage,
        int portCount,
        List<Integer> portStates,
        int signalStrength,
        int ambientTemperature
) {

    public DeviceHeartbeat21 {
        portStates = List.copyOf(portStates);
        if (portStates.size() != portCount) {
            throw new IllegalArgumentException("portStates size must match portCount");
        }
    }

    public Double ambientTemperatureCelsius() {
        return ambientTemperature == 0 ? null : ambientTemperature - 65.0;
    }
}
