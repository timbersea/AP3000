package com.ap3000.protocol.model;

/**
 * One 8-byte entry in command 0x35.
 */
public record SubDeviceVersion(int deviceType, int reserved, int minimumVersion, long physicalId) {
}
