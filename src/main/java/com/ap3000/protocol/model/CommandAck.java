package com.ap3000.protocol.model;

/**
 * One-byte result returned by commands 0x31, 0x32, 0x33, 0x34 and 0x3A.
 */
public record CommandAck(int result) {

    public boolean success() {
        return result == 0;
    }
}
