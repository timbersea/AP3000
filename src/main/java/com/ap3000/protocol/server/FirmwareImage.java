package com.ap3000.protocol.server;

import java.util.Arrays;

/**
 * Immutable firmware image.
 */
public record FirmwareImage(String name, byte[] content) {

    public FirmwareImage {
        if (content == null || content.length == 0) {
            throw new IllegalArgumentException("firmware content must not be empty");
        }
        name = name == null || name.isBlank() ? "unnamed-firmware" : name;
        content = content.clone();
    }

    @Override
    public byte[] content() {
        return content.clone();
    }

    public int size() {
        return content.length;
    }

    @Override
    public String toString() {
        return "FirmwareImage{name='" + name + "', size=" + content.length + '}';
    }
}
