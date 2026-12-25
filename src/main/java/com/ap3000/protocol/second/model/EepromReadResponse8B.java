package com.ap3000.protocol.second.model;

/**
 * Device answer to 0x8B.
 */
public record EepromReadResponse8B(int result, byte[] data) {

    public EepromReadResponse8B {
        data = data == null ? new byte[0] : data.clone();
    }

    @Override
    public byte[] data() {
        return data.clone();
    }

    public boolean success() {
        return result == 0;
    }
}
