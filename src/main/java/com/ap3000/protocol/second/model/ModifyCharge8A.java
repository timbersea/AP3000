package com.ap3000.protocol.second.model;

/**
 * Server downlink 0x8A (modify charging duration or energy).
 */
public record ModifyCharge8A(int feeMode, int port, int chargeDurationOrEnergy) {

    public ModifyCharge8A {
        if (feeMode < 0 || feeMode > 2) {
            throw new IllegalArgumentException("feeMode must be 0..2");
        }
        if (port < 0 || port > 0xFF) {
            throw new IllegalArgumentException("port must be 0..255");
        }
        if (chargeDurationOrEnergy < 0 || chargeDurationOrEnergy > 0xFFFF) {
            throw new IllegalArgumentException("chargeDurationOrEnergy must be 0..65535");
        }
    }
}
