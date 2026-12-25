package com.ap3000.protocol.model;

/**
 * Three-byte answer used by both upgrade commands.
 * <p>
 * For 0xFA the second field is either "request upgrade, fixed 0000" or the current packet.
 * A value of 0 therefore denotes a trigger/request response, and a value >= 1 denotes a
 * packet acknowledgement.
 */
public record UpgradeResponse(int result, int currentPacket) {

    public boolean success() {
        return result == 0;
    }

    public boolean isUpgradeRequest() {
        return currentPacket == 0;
    }
}
