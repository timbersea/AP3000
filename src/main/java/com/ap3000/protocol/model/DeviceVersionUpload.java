package com.ap3000.protocol.model;

import java.util.List;

/**
 * Payload of command 0x35 (sub-device type/version upload).
 */
public record DeviceVersionUpload(List<SubDeviceVersion> devices) {

    public DeviceVersionUpload {
        devices = List.copyOf(devices == null ? List.of() : devices);
        if (devices.size() > 255) {
            throw new IllegalArgumentException("at most 255 sub-device entries fit in command 0x35");
        }
    }
}
