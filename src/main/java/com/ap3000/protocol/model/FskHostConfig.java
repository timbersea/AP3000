package com.ap3000.protocol.model;

import java.util.List;

/**
 * Payload of command 0x3A (FSK host frequency and sub-device ids).
 */
public record FskHostConfig(int hostFrequency, List<Long> subDeviceIds) {

    public FskHostConfig {
        if (hostFrequency < 0 || hostFrequency > 0xFFFF) {
            throw new IllegalArgumentException("hostFrequency must be 0..65535");
        }
        subDeviceIds = List.copyOf(subDeviceIds == null ? List.of() : subDeviceIds);
        if (subDeviceIds.size() > 255) {
            throw new IllegalArgumentException("at most 255 sub-device ids fit in command 0x3A");
        }
        for (Long id : subDeviceIds) {
            if (id == null || id < 0 || id > 0xFFFF_FFFFL) {
                throw new IllegalArgumentException("sub-device id must be an unsigned 32-bit value");
            }
        }
    }
}
