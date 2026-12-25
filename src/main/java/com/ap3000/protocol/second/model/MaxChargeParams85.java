package com.ap3000.protocol.second.model;

/**
 * Server downlink 0x85 (maximum charging duration and power).
 */
public record MaxChargeParams85(int maxChargeTime, int maxChargePower) {

    public MaxChargeParams85 {
        if (maxChargeTime < 0 || maxChargeTime > 0xFFFF) {
            throw new IllegalArgumentException("maxChargeTime must be 0..65535");
        }
        if (maxChargePower < 0 || maxChargePower > 0xFFFF) {
            throw new IllegalArgumentException("maxChargePower must be 0..65535");
        }
    }
}
