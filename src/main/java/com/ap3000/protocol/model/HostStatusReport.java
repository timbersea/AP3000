package com.ap3000.protocol.model;

/**
 * Payload of command 0x17 (host periodic status report).
 * <p>
 * Raw values keep the units from the protocol: voltage 0.1 V, current 0.01 A,
 * energy 0.01 kWh, leakage 1 mA. Temperatures are not assigned a unit by the document
 * and are exposed as unsigned bytes.
 */
public record HostStatusReport(
        int switchState,
        int currentTemperature,
        int currentVoltage,
        int currentCurrent,
        long cumulativeEnergy,
        int meterCurrent,
        long meterEnergy,
        int smokeAlarm,
        int alarmRelay,
        int leakageCurrent,
        int liveWireTemperature,
        int neutralWireTemperature,
        int lockState,
        int breakerStyle
) {

    public boolean switchClosed() {
        return switchState == 1;
    }

    public boolean smokeAlarmActive() {
        return smokeAlarm == 1;
    }

    public boolean alarmRelayClosed() {
        return alarmRelay == 1;
    }

    public boolean lockEngaged() {
        return lockState == 1;
    }

    public double voltageVolts() {
        return currentVoltage / 10.0;
    }

    public double currentAmperes() {
        return currentCurrent / 100.0;
    }

    public double cumulativeEnergyKwh() {
        return cumulativeEnergy / 100.0;
    }

    public double meterCurrentAmperes() {
        return meterCurrent / 100.0;
    }

    public double meterEnergyKwh() {
        return meterEnergy / 100.0;
    }
}
