package com.ap3000.protocol.model;

/**
 * Server-to-device firmware data packet for 0xFA (200-byte chunk) or 0xF9 (256-byte chunk).
 */
public record UpgradePacket(int totalPackets, int currentPacket, byte[] firmwareChunk) {

    public UpgradePacket {
        if (totalPackets < 1 || totalPackets > 0xFFFF) {
            throw new IllegalArgumentException("totalPackets must be 1..65535");
        }
        if (currentPacket < 1 || currentPacket > 0xFFFF) {
            throw new IllegalArgumentException("currentPacket must be 1..65535");
        }
        if (firmwareChunk == null) {
            throw new IllegalArgumentException("firmwareChunk must not be null");
        }
        firmwareChunk = firmwareChunk.clone();
    }

    @Override
    public byte[] firmwareChunk() {
        return firmwareChunk.clone();
    }
}
