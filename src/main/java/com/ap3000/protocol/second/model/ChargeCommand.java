package com.ap3000.protocol.second.model;

/**
 * Server downlink 0x82 (start/stop charging).
 * <p>
 * The explicitly sized fields total 34 data bytes. Notes 17 and 18 describe two additional
 * 1-byte flags whose lengths are missing from the table; when both optional flags are supplied
 * they are appended at the end (36 data bytes), otherwise the 34-byte form is encoded.
 */
public record ChargeCommand(
        int feeMode,
        long balanceOrValidity,
        int port,
        int chargeCommand,
        int chargeDurationOrEnergy,
        OrderNumber orderNumber,
        int maxChargeDuration,
        int maxChargePower,
        int qrLight,
        int longChargeMode,
        int extraFloatTime,
        int skipShortCircuitCheck,
        Integer ignoreUserUnplug,
        Integer forceFullStop
) {

    public ChargeCommand {
        requireRange("feeMode", feeMode, 0, 3);
        requireRange("balanceOrValidity", balanceOrValidity, 0, 0xFFFF_FFFFL);
        requireRange("port", port, 0, 0xFF);
        requireRange("chargeCommand", chargeCommand, 0, 1);
        requireRange("chargeDurationOrEnergy", chargeDurationOrEnergy, 0, 0xFFFF);
        requireRange("maxChargeDuration", maxChargeDuration, 0, 0xFFFF);
        requireRange("maxChargePower", maxChargePower, 0, 0xFFFF);
        requireRange("qrLight", qrLight, 0, 1);
        requireRange("longChargeMode", longChargeMode, 0, 1);
        requireRange("extraFloatTime", extraFloatTime, 0, 0xFFFF);
        requireRange("skipShortCircuitCheck", skipShortCircuitCheck, 0, 1);
        if (orderNumber == null) {
            throw new IllegalArgumentException("orderNumber must not be null");
        }
        if ((ignoreUserUnplug == null) != (forceFullStop == null)) {
            throw new IllegalArgumentException("ignoreUserUnplug and forceFullStop must be supplied together");
        }
        if (ignoreUserUnplug != null) {
            requireRange("ignoreUserUnplug", ignoreUserUnplug, 0, 1);
            requireRange("forceFullStop", forceFullStop, 0, 1);
        }
    }

    private static void requireRange(String name, long value, long min, long max) {
        if (value < min || value > max) {
            throw new IllegalArgumentException(name + " must be in " + min + ".." + max);
        }
    }

    public boolean hasExtendedFlags() {
        return ignoreUserUnplug != null;
    }

    public boolean start() {
        return chargeCommand == 1;
    }
}
